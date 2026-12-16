// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.VERY_NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [AcceptQuestBar]: what each way accepting can stand shows, and what its button does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class AcceptQuestBarTest {
  @get:Rule val compose = createComposeRule()

  private var accepts = 0

  private fun show(state: VenuePageUiState) {
    compose.setContent { AroundAppTheme { AcceptQuestBar(state, onAccept = { accepts++ }) } }
  }

  private fun plural(@PluralsRes id: Int, count: Int) =
      ApplicationProvider.getApplicationContext<Context>()
          .resources
          .getQuantityString(id, count, count)

  private fun text(@StringRes id: Int, vararg args: Any) =
      ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

  private val button
    get() = compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON)

  @Test
  fun showsNothingWhileNoQuestIsPicked() {
    show(LOADED)

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BAR).assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onANarrowPhoneWithALargeFontTheAcceptButtonFitsAndCentresItsWrappedLabel() {
    // Its longest label, after its icon
    show(LOADED.copy(selectedQuestId = "a", acceptedParties = mapOf("a" to 1)))

    // The button's Figma height
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.ACCEPT_QUEST_BUTTON,
        text(R.string.accept_quest_accepted),
        minHeight = ACCEPT_BAR_BUTTON_HEIGHT,
    )
  }

  @Test
  // "Submit proof" needs a second line only on a very narrow screen
  @Config(qualifiers = VERY_NARROW_PHONE, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onAVeryNarrowScreenWithALargeFontTheSubmitProofButtonFitsAndCentresItsWrappedLabel() {
    compose.setContent {
      AroundAppTheme {
        AcceptQuestBar(LOADED.copy(selectedQuestId = "a"), onAccept = {}, onSubmitProof = {})
      }
    }

    // The button's Figma height
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.SUBMIT_PROOF_BUTTON,
        text(R.string.submit_proof),
        minHeight = ACCEPT_BAR_BUTTON_HEIGHT,
    )
  }

  @Test
  // "Send new proof" needs a second line only on a very narrow screen
  @Config(qualifiers = VERY_NARROW_PHONE, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onAVeryNarrowScreenWithALargeFontTheSendNewProofButtonFitsAndCentresItsWrappedLabel() {
    compose.setContent {
      AroundAppTheme { ProofBar(CompletionStatus.REJECTED, onSendNewProof = {}) }
    }

    // The button's Figma height
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.SEND_NEW_PROOF_BUTTON,
        text(R.string.send_new_proof),
        minHeight = ACCEPT_BAR_BUTTON_HEIGHT,
    )
  }

  @Test
  fun theNewProofButtonCallsItsAction() {
    var opened = 0
    compose.setContent {
      AroundAppTheme { ProofBar(CompletionStatus.REJECTED, onSendNewProof = { opened++ }) }
    }

    compose.onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsEnabled().performClick()

    assertEquals(1, opened)
  }

  @Test
  fun aPendingProofGetsTheNewProofButtonToo() {
    var opened = 0
    compose.setContent {
      AroundAppTheme { ProofBar(CompletionStatus.PENDING, onSendNewProof = { opened++ }) }
    }

    compose.onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsEnabled().performClick()

    assertEquals(1, opened)
  }

  @Test
  fun anApprovedProofIsFinalSoItGetsNoNewProofButton() {
    compose.setContent {
      AroundAppTheme { ProofBar(CompletionStatus.APPROVED, onSendNewProof = {}) }
    }

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BAR).assertExists()
    compose.onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON).assertDoesNotExist()
  }

  @Test
  fun aPickedQuestShowsAnAcceptButtonThatAccepts() {
    show(LOADED.copy(selectedQuestId = "a"))

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BAR).assertIsDisplayed()
    button.assertIsEnabled().assertTextContains(text(R.string.accept_quest))
    button.performClick()

    assertEquals(1, accepts)
  }

  @Test
  fun offlineTheButtonCannotAccept() {
    show(LOADED.copy(selectedQuestId = "a", offline = true))

    button.assertIsNotEnabled()
  }

  @Test
  fun acceptingShowsASkeletonInsteadOfASpinnerAndCannotBeTappedAgain() {
    show(LOADED.copy(selectedQuestId = "a", acceptingQuestIds = setOf("a")))

    button
        .assertIsNotEnabled()
        .assertContentDescriptionEquals(text(R.string.accept_quest_accepting))
    compose.onNodeWithText(text(R.string.accept_quest)).assertDoesNotExist()
    compose
        .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        .assertCountEquals(0)
    button.performClick()

    assertEquals(0, accepts)
  }

  @Test
  fun waitingToSendDisablesTheButtonAndSaysItWillBeSentWhenOnline() {
    show(
        LOADED.copy(
            selectedQuestId = "a",
            acceptedParties = mapOf("a" to 1),
            reservationIds = mapOf("a" to "r1"),
            unsentIds = setOf("r1"),
        )
    )

    button.assertIsNotEnabled().assertTextContains(text(R.string.waiting_to_send))
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_SENDING).assertIsDisplayed()
    compose.onNodeWithText(text(R.string.accept_quest_accepted)).assertDoesNotExist()
  }

  @Test
  fun acceptedDisablesTheButtonAndSaysTheVenueIsToApprove() {
    show(LOADED.copy(selectedQuestId = "a", acceptedParties = mapOf("a" to 1)))

    button.assertIsNotEnabled().assertTextContains(text(R.string.accept_quest_accepted))
    button.performClick()

    assertEquals(0, accepts)
  }

  @Test
  fun aFailureShowsTheErrorAndAButtonToTryAgain() {
    show(LOADED.copy(selectedQuestId = "a", failedQuestIds = setOf("a")))

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_FAILED).assertIsDisplayed()
    button.assertIsEnabled().assertTextContains(text(R.string.try_again))
    button.performClick()

    assertEquals(1, accepts)
  }

  @Test
  fun beforeAcceptingItSaysAcceptingStartsAPartyAndTheQuestCanStillBeAccepted() {
    show(LOADED.copy(selectedQuestId = "b"))

    compose
        .onNodeWithTag(C.Tag.ACCEPT_QUEST_NEEDS_MORE)
        .assertTextEquals(plural(R.plurals.accept_quest_starts_party, 2))
    button.assertIsEnabled().performClick()

    assertEquals(1, accepts)
  }

  @Test
  fun aQuestThatNeedsNobodyElseSaysNothingAboutParties() {
    show(LOADED.copy(selectedQuestId = "a"))

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_NEEDS_MORE).assertDoesNotExist()
  }

  @Test
  fun onceAcceptedItSaysHowManyMoreThePartyNeedsAndThatTheyJoinWithItsCode() {
    show(LOADED.copy(selectedQuestId = "b", acceptedParties = mapOf("b" to 2)))

    compose
        .onNodeWithTag(C.Tag.ACCEPT_QUEST_NEEDS_MORE)
        .assertTextEquals(plural(R.plurals.accept_quest_party_needs_more, 1))
  }

  @Test
  fun whenAcceptingIsUnavailableTheButtonIsDisabledAndWhyIsShown() {
    show(LOADED.copy(selectedQuestId = "a", acceptAvailable = false))

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_UNAVAILABLE).assertIsDisplayed()
    button.assertIsNotEnabled().performClick()

    assertEquals(0, accepts)
  }

  @Test
  fun aFailureWithAcceptingUnavailableSaysOnlyThatAndOffersNoRetry() {
    show(LOADED.copy(selectedQuestId = "a", failedQuestIds = setOf("a"), acceptAvailable = false))

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_UNAVAILABLE).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_FAILED).assertDoesNotExist()
    button.assertIsNotEnabled().assertTextContains(text(R.string.accept_quest))
  }

  @Test
  fun aQuestWaitingToSendDoesNotAlsoSayAcceptingIsUnavailable() {
    show(
        LOADED.copy(
            selectedQuestId = "a",
            acceptedParties = mapOf("a" to 1),
            reservationIds = mapOf("a" to "r1"),
            unsentIds = setOf("r1"),
            acceptAvailable = false,
        )
    )

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_UNAVAILABLE).assertDoesNotExist()
    button.assertIsNotEnabled().assertTextContains(text(R.string.waiting_to_send))
  }

  @Test
  fun anAcceptedQuestDoesNotAlsoSayAcceptingIsUnavailable() {
    show(
        LOADED.copy(
            selectedQuestId = "a",
            acceptedParties = mapOf("a" to 1),
            acceptAvailable = false,
        )
    )

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_UNAVAILABLE).assertDoesNotExist()
    button.assertIsNotEnabled().assertTextContains(text(R.string.accept_quest_accepted))
  }

  private companion object {
    fun quest(id: String, minPartySize: Int) =
        VenuePageQuest(
            questId = id,
            title = "Quest $id",
            description = "",
            requirements = "",
            proofType = ProofType.PHOTO,
            minPartySize = minPartySize,
            reward = null,
        )

    /** Quest "a" needs just the explorer; "b" needs three people. */
    val LOADED =
        VenuePageUiState(
            status = VenuePageStatus.LOADED,
            venueName = "Café Lumen",
            quests = listOf(quest("a", minPartySize = 1), quest("b", minPartySize = 3)),
        )
  }
}
