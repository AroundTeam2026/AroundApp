// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.review

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.VERY_NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import com.github.aroundteam2026.aroundapp.ui.theme.assertSameHeight
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests the Review proof screen: what it shows of a photo or a written answer, its buttons and
 * reject sheet, and, on the real ViewModel, a failed answer and a proof once reviewed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w413dp-h917dp-mdpi")
class ReviewProofScreenTest {
  @get:Rule val compose = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private var approvals = 0
  private val rejections = mutableListOf<String>()
  private var retries = 0
  private var backs = 0
  private var state by mutableStateOf(PHOTO)

  /** Shows [initial]; a test changes [state] afterwards to move the screen on. */
  private fun show(initial: ReviewProofUiState) {
    state = initial
    compose.setContent {
      AroundAppTheme {
        ReviewProofContent(
            state,
            onApprove = { approvals++ },
            onReject = { rejections += it },
            onRetry = { retries++ },
            onBack = { backs++ },
            clock = CLOCK,
        )
      }
    }
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  /** The colour just inside the start of the tag saying where the proof stands. */
  private fun statusTagColor(): Color {
    val tag = node(C.Tag.REVIEW_PROOF_STATUS).captureToImage().toPixelMap()
    return tag[EDGE_INSET_PX, tag.height / 2]
  }

  private fun SemanticsNodeInteraction.text() =
      fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

  private fun partyOf(size: Int) =
      context.resources.getQuantityString(R.plurals.dashboard_party_size, size, size)

  private fun openTheSheet() {
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).performClick()
    compose.waitForIdle()
  }

  @Test
  fun showsWhoSentThePhotoForWhichQuestAndWhatApprovingGives() {
    show(PHOTO)

    assertEquals(EXPLORER, node(C.Tag.REVIEW_PROOF_EXPLORER).text())
    assertEquals(
        string(R.string.review_proof_party_and_sent, partyOf(4), TWO_MIN_AGO),
        node(C.Tag.REVIEW_PROOF_SENT).text(),
    )
    compose.onNodeWithText(string(R.string.review_proof_pending)).assertIsDisplayed()
    assertEquals(AroundColors.Lavender, statusTagColor())
    assertEquals("Find the hidden fox", node(C.Tag.REVIEW_PROOF_QUEST).text())
    assertEquals(
        string(R.string.review_proof_requirements, "Order any drink."),
        node(C.Tag.REVIEW_PROOF_REQUIREMENTS).text(),
    )
    assertEquals(
        string(R.string.review_proof_reward_party, EXPLORER, "Free croissant"),
        node(C.Tag.REVIEW_PROOF_HINT).text(),
    )
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsEnabled()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertIsEnabled()
  }

  @Test
  // Each button has half the width, but its label needs a second line only on a very narrow screen
  @Config(qualifiers = VERY_NARROW_PHONE, fontScale = LARGE_FONT)
  fun onAVeryNarrowScreenWithALargeFontTheRejectAndApproveButtonsFitAndCentreTheirWrappedLabels() {
    show(PHOTO)

    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.REVIEW_PROOF_REJECT,
        string(R.string.review_proof_reject),
    )
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.REVIEW_PROOF_APPROVE,
        string(R.string.review_proof_approve),
    )
  }

  @Test
  fun aDownloadedPhotoIsShown() {
    show(PHOTO)

    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE)
        .assertIsDisplayed()
        .assertContentDescriptionEquals(string(R.string.review_proof_photo_description, EXPLORER))
  }

  // The ViewModel turns bytes that aren't an image into ProofPhoto.Failed, with a retry
  @Test
  fun onlyAnImageDecodes() = runBlocking {
    assertNotNull(decodePhoto(pngBytes()))
    assertNull(decodePhoto(ByteArray(0)))
    assertNull(decodePhoto(byteArrayOf(1, 2, 3)))
  }

  @Test
  fun tappingTheDownloadedPhotoOpensItFullScreen() {
    show(PHOTO)
    node(C.Tag.REVIEW_PROOF_PHOTO_ZOOM).assertIsDisplayed()

    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE).performClick()

    node(C.Tag.PROOF_VIEWER).assertIsDisplayed()
    assertEquals(EXPLORER, node(C.Tag.PROOF_VIEWER_TITLE).text())
    assertEquals(
        string(R.string.proof_viewer_quest_and_sent, "Find the hidden fox", TWO_MIN_AGO),
        node(C.Tag.PROOF_VIEWER_SUBTITLE).text(),
    )
  }

  @Test
  fun tappingTheTapToZoomChipOpensThePhotoFullScreen() {
    show(PHOTO)

    node(C.Tag.REVIEW_PROOF_PHOTO_ZOOM).performClick()

    node(C.Tag.PROOF_VIEWER).assertIsDisplayed()
  }

  @Test
  fun theFullScreenPhotoOfAnUnknownExplorerJustSentSaysSo() {
    show(PHOTO.copy(explorerName = null, questTitle = null, sentAt = NOW))

    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE).performClick()

    assertEquals(string(R.string.dashboard_unknown_explorer), node(C.Tag.PROOF_VIEWER_TITLE).text())
    assertEquals(
        string(
            R.string.proof_viewer_quest_and_sent_just_now,
            string(R.string.dashboard_unknown_quest),
        ),
        node(C.Tag.PROOF_VIEWER_SUBTITLE).text(),
    )
  }

  // The full-screen photo takes Back first: it closes, and the venue stays on the review
  @Test
  fun backClosesTheFullScreenPhotoAndStaysOnTheReview() {
    show(PHOTO)
    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE).performClick()
    compose.waitForIdle()

    Espresso.pressBack()
    compose.waitForIdle()

    node(C.Tag.PROOF_VIEWER).assertDoesNotExist()
    node(C.Tag.REVIEW_PROOF_SCREEN).assertIsDisplayed()
    assertEquals(0, backs)
  }

  @Test
  fun aPhotoNotDownloadedHasNothingToZoom() {
    show(PHOTO.copy(photo = ProofPhoto.Failed))

    node(C.Tag.REVIEW_PROOF_PHOTO_ZOOM).assertDoesNotExist()
  }

  @Test
  fun aPhotoBeingDownloadedShowsNeitherTheImageNorThePlaceholder() {
    show(PHOTO.copy(photo = ProofPhoto.Loading))

    node(C.Tag.REVIEW_PROOF_PHOTO).assertIsDisplayed()
    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE).assertDoesNotExist()
    compose.onNodeWithText(string(R.string.review_proof_photo)).assertDoesNotExist()
  }

  @Test
  fun aPhotoThatFailedToDownloadCanBeDownloadedAgain() {
    show(PHOTO.copy(photo = ProofPhoto.Failed))

    compose.onNodeWithText(string(R.string.review_proof_photo)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_PHOTO_RETRY).performClick()

    assertEquals(1, retries)
  }

  // Until the proof's details are read, the photo has no state yet
  @Test
  fun aPhotoNotReadYetShowsThePlaceholderWithoutARetry() {
    show(PHOTO.copy(photo = null))

    compose.onNodeWithText(string(R.string.review_proof_photo)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.offline_photo_loads_later)).assertDoesNotExist()
    node(C.Tag.REVIEW_PROOF_PHOTO_RETRY).assertDoesNotExist()
  }

  // The ViewModel downloads it by itself once back online, so there is nothing to retry
  @Test
  fun aPhotoNotDownloadedOfflineSaysItLoadsOnceBackOnline() {
    show(PHOTO.copy(photo = ProofPhoto.Offline, offline = true))

    compose.onNodeWithText(string(R.string.review_proof_photo)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.offline_photo_loads_later)).assertIsDisplayed()
    node(C.Tag.REVIEW_PROOF_PHOTO_RETRY).assertDoesNotExist()
    node(C.Tag.REVIEW_PROOF_PHOTO_IMAGE).assertDoesNotExist()
  }

  // An approval is final, so the venue must have seen the photo it approves
  @Test
  fun aPhotoNotShownYetCanOnlyBeRejected() {
    show(PHOTO.copy(photo = ProofPhoto.Failed))

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertIsEnabled()
  }

  @Test
  fun aWrittenAnswerIsShownForASoloVisit() {
    show(ANSWER)

    assertEquals("Mochi, the orange one.", node(C.Tag.REVIEW_PROOF_ANSWER).text())
    compose
        .onNodeWithText(string(R.string.review_proof_answer_label).uppercase())
        .assertIsDisplayed()
    node(C.Tag.REVIEW_PROOF_PHOTO).assertDoesNotExist()
    assertEquals(
        string(
            R.string.review_proof_party_and_sent,
            string(R.string.dashboard_proof_solo),
            TWO_MIN_AGO,
        ),
        node(C.Tag.REVIEW_PROOF_SENT).text(),
    )
    assertEquals(
        string(R.string.review_proof_reward_solo, "Nora B.", "Free croissant"),
        node(C.Tag.REVIEW_PROOF_HINT).text(),
    )
  }

  @Test
  fun whatIsNotKnownFallsBackOrIsLeftOut() {
    show(
        ANSWER.copy(
            explorerName = null,
            partySize = 0,
            questTitle = null,
            requirements = null,
            reward = null,
        )
    )

    assertEquals(
        string(R.string.dashboard_unknown_explorer),
        node(C.Tag.REVIEW_PROOF_EXPLORER).text(),
    )
    assertEquals(
        string(R.string.review_proof_sent, TWO_MIN_AGO),
        node(C.Tag.REVIEW_PROOF_SENT).text(),
    )
    assertEquals(string(R.string.dashboard_unknown_quest), node(C.Tag.REVIEW_PROOF_QUEST).text())
    node(C.Tag.REVIEW_PROOF_REQUIREMENTS).assertDoesNotExist()
    node(C.Tag.REVIEW_PROOF_HINT).assertDoesNotExist()
  }

  @Test
  fun aProofSentUnderAMinuteAgoWasSentJustNow() {
    show(PHOTO.copy(sentAt = NOW - 10_000L))

    assertEquals(
        string(R.string.review_proof_party_and_sent_just_now, partyOf(4)),
        node(C.Tag.REVIEW_PROOF_SENT).text(),
    )
  }

  @Test
  fun aProofOfAnUnknownPartySentJustNowSaysOnlyThat() {
    show(PHOTO.copy(partySize = 0, sentAt = NOW))

    assertEquals(string(R.string.review_proof_sent_just_now), node(C.Tag.REVIEW_PROOF_SENT).text())
  }

  @Test
  fun approveAndBackCallTheirActions() {
    show(PHOTO)

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_BACK).performClick()

    assertEquals(1, approvals)
    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  fun whileAnApprovalIsSavedOnANarrowPhoneWithALargeFontBothButtonsAreAsTallAsEachOther() {
    show(PHOTO)
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()

    state = PHOTO.copy(saving = true)
    compose.waitForIdle()

    // The spinner and "Approving…" wrap here and "Reject" doesn't: the row keeps the pair even
    compose.assertSameHeight(C.Tag.REVIEW_PROOF_REJECT, C.Tag.REVIEW_PROOF_APPROVE)
  }

  @Test
  fun whileAnApprovalIsSavedNothingCanBeTapped() {
    show(PHOTO)
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()

    state = PHOTO.copy(saving = true)
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsNotEnabled()
    compose.onNodeWithText(string(R.string.review_proof_approving)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_BACK).assertIsNotEnabled()
    assertEquals(
        string(R.string.review_proof_sending, EXPLORER),
        node(C.Tag.REVIEW_PROOF_HINT).text(),
    )
  }

  @Test
  fun offlineTheHintShowsAndNeitherButtonCanBeTapped() {
    show(PHOTO)
    compose.onNodeWithTag(C.Tag.OFFLINE_HINT).assertDoesNotExist()

    state = PHOTO.copy(offline = true)
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.OFFLINE_HINT).assertIsDisplayed()
    compose
        .onNodeWithText(string(R.string.offline_review_needs_connection), useUnmergedTree = true)
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertIsNotEnabled()
  }

  @Test
  fun rejectOpensTheSheetWhichSendsItsReason() {
    show(ANSWER)
    openTheSheet()

    compose.onNodeWithTag(C.Tag.REJECT_PROOF_SHEET).assertIsDisplayed()
    // A written answer: the sheet leaves out the reasons about photos
    compose
        .onNodeWithTag("${C.Tag.REJECT_PROOF_REASON}_${RejectReason.BLURRY.name}")
        .assertDoesNotExist()
    compose
        .onNodeWithTag("${C.Tag.REJECT_PROOF_REASON}_${RejectReason.NO_MATCH.name}")
        .performClick()
    compose.onNodeWithTag(C.Tag.REJECT_PROOF_CONFIRM).performClick()

    assertEquals(listOf(string(R.string.reject_proof_reason_no_match)), rejections)
    compose.onNodeWithTag(C.Tag.REJECT_PROOF_SHEET).assertIsDisplayed()
  }

  @Test
  fun aRejectionBeingSavedShowsOnTheSheetNotOnApprove() {
    show(PHOTO)
    openTheSheet()

    state = PHOTO.copy(saving = true)
    compose.waitForIdle()

    compose.onNodeWithText(string(R.string.reject_proof_rejecting)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.review_proof_approving)).assertDoesNotExist()
  }

  // Otherwise the sheet would reopen empty once the proof loads again
  @Test
  fun aProofThatFailsToLoadClosesTheSheetForGood() {
    show(PHOTO)
    openTheSheet()

    state = ReviewProofUiState(status = ReviewProofStatus.FAILED)
    compose.waitForIdle()
    state = PHOTO
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.REJECT_PROOF_SHEET).assertDoesNotExist()
  }

  // Leaving would cancel the answer being saved, even while the proof can't be shown
  @Test
  fun backWaitsForAnAnswerAlsoWhileTheProofFailsToLoad() {
    show(ReviewProofUiState(status = ReviewProofStatus.FAILED, saving = true))

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_BACK).assertIsNotEnabled()
  }

  // A party of 0 couldn't be read: it may be solo or a whole party
  @Test
  fun anUnknownPartyGetsTheRewardHintWithoutWho() {
    show(PHOTO.copy(partySize = 0))

    assertEquals(
        string(R.string.review_proof_reward_unknown_party, "Free croissant"),
        node(C.Tag.REVIEW_PROOF_HINT).text(),
    )
  }

  @Test
  fun closingTheSheetRejectsNothing() {
    show(PHOTO)
    openTheSheet()

    compose.onNodeWithTag(C.Tag.REJECT_PROOF_BACK).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.REJECT_PROOF_SHEET).assertDoesNotExist()
    assertEquals(emptyList<String>(), rejections)
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsEnabled()
  }

  @Test
  fun aReviewedProofClosesTheSheet() {
    show(PHOTO)
    openTheSheet()

    state = PHOTO.copy(proofStatus = CompletionStatus.APPROVED)
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.REJECT_PROOF_SHEET).assertDoesNotExist()
  }

  @Test
  fun aProofBeingReadShowsASpinnerAndNoButtons() {
    show(ReviewProofUiState())

    node(C.Tag.REVIEW_PROOF_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertDoesNotExist()
  }

  @Test
  fun aProofThatCannotBeReadCanBeReadAgain() {
    show(ReviewProofUiState(status = ReviewProofStatus.FAILED))

    node(C.Tag.REVIEW_PROOF_LOAD_FAILED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_RETRY).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun thePreviewsShowAPhotoAnAnswerAndOffline() {
    // Each preview, with the tag of what it must show
    fun preview(tag: String, draw: @Composable () -> Unit) = draw to tag
    val previews =
        listOf(
            preview(C.Tag.REVIEW_PROOF_PHOTO) { ReviewProofPhotoPreview() },
            preview(C.Tag.REVIEW_PROOF_ANSWER) { ReviewProofAnswerPreview() },
            preview(C.Tag.OFFLINE_HINT) { ReviewProofOfflinePreview() },
        )
    var shown by mutableStateOf(previews.first().first)
    compose.setContent { shown() }

    previews.forEach { (preview, tag) ->
      shown = preview
      compose.waitForIdle()
      compose.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
    }
  }

  @Test
  fun aFailedAnswerShowsTheSnackbarOnce() {
    val fakes = ReviewProofOnFakes()
    val viewModel = fakes.reviewProof(runBlocking { fakes.sendProof() })
    compose.setContent { AroundAppTheme { ReviewProofScreen(viewModel, onBack = { backs++ }) } }
    fakes.completions.forcedFailure = IllegalStateException("offline")

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(string(R.string.review_proof_answer_failed)).assertIsDisplayed()
    assertFalse(viewModel.uiState.value.updateFailed)
    assertEquals(0, backs)
  }

  @Test
  fun aReviewedProofReturnsToTheDashboardOnce() {
    val fakes = ReviewProofOnFakes()
    val viewModel = fakes.reviewProof(runBlocking { fakes.sendProof() })
    compose.setContent { AroundAppTheme { ReviewProofScreen(viewModel, onBack = { backs++ }) } }

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()
    compose.waitForIdle()

    assertEquals(1, backs)
  }

  @Test
  fun aRejectedProofShowsItsReasonAndOnlyApprove() {
    show(
        PHOTO.copy(proofStatus = CompletionStatus.REJECTED, rejectReason = "Not taken at the venue")
    )

    node(C.Tag.PROOF_REJECT_REASON).assertIsDisplayed()
    compose.onNodeWithText("Not taken at the venue").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.review_proof_rejected)).assertIsDisplayed()
    assertEquals(AroundColors.Error, statusTagColor())
    compose.onNodeWithText(string(R.string.review_proof_pending)).assertDoesNotExist()
    // The photo is still there to look at
    node(C.Tag.REVIEW_PROOF_PHOTO).assertIsDisplayed()
    // It can't be rejected again, but the venue can change its mind (#608)
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_REJECT).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertIsEnabled().performClick()
    assertEquals(1, approvals)
  }

  @Test
  fun approvingARejectedProofReturnsToTheDashboard() {
    val fakes = ReviewProofOnFakes()
    val id = runBlocking { fakes.sendProof() }
    runBlocking { fakes.completions.reject(id, "Blurry").getOrThrow() }
    val viewModel = fakes.reviewProof(id)
    compose.setContent { AroundAppTheme { ReviewProofScreen(viewModel, onBack = { backs++ }) } }
    compose.waitForIdle()
    assertEquals(0, backs)

    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()
    compose.waitForIdle()

    assertEquals(1, backs)
  }

  @Test
  fun anApprovedProofSaysSoWithoutAReason() {
    show(ANSWER.copy(proofStatus = CompletionStatus.APPROVED))

    compose.onNodeWithText(string(R.string.review_proof_approved)).assertIsDisplayed()
    assertEquals(AroundColors.Tertiary, statusTagColor())
    node(C.Tag.PROOF_REJECT_REASON).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).assertDoesNotExist()
  }

  @Test
  fun aRejectedProofStaysOpenUntilItIsAnsweredElsewhere() {
    val fakes = ReviewProofOnFakes()
    val id = runBlocking { fakes.sendProof() }
    runBlocking { fakes.completions.reject(id, "Blurry").getOrThrow() }
    val viewModel = fakes.reviewProof(id)
    compose.setContent { AroundAppTheme { ReviewProofScreen(viewModel, onBack = { backs++ }) } }
    compose.waitForIdle()

    compose.onNodeWithText("Blurry").assertIsDisplayed()
    assertEquals(0, backs)

    runBlocking { fakes.completions.approve(id).getOrThrow() }
    compose.waitForIdle()

    assertEquals(1, backs)
  }

  /** A real image's bytes, as a downloaded photo would be. */
  private fun pngBytes(): ByteArray {
    val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
    return ByteArrayOutputStream()
        .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        .toByteArray()
  }

  private companion object {
    const val EXPLORER = "yusuf.s"
    const val NOW = 1_800_000_000_000L
    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneId.of("UTC"))
    // How far into the status tag to read its colour, clear of its rounded ends and its text
    const val EDGE_INSET_PX = 3
    val TWO_MIN_AGO =
        DateUtils.getRelativeTimeSpanString(
                NOW - 2 * DateUtils.MINUTE_IN_MILLIS,
                NOW,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            )
            .toString()

    val PHOTO =
        ReviewProofUiState(
            status = ReviewProofStatus.LOADED,
            explorerName = EXPLORER,
            partySize = 4,
            sentAt = NOW - 2 * DateUtils.MINUTE_IN_MILLIS,
            questTitle = "Find the hidden fox",
            requirements = "Order any drink.",
            reward = Reward.FreeItem("croissant", specifics = null),
            proof = Proof.Photo("gs://around/proofs/p.jpg"),
            photo = ProofPhoto.Loaded(ImageBitmap(4, 4)),
        )

    val ANSWER =
        PHOTO.copy(
            explorerName = "Nora B.",
            partySize = 1,
            proof = Proof.Text("Mochi, the orange one."),
            photo = null,
        )
  }
}
