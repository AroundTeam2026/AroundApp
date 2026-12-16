// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.TEST_PROOF_PHOTO
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.DiscountUnit
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests the screen with the whole of a quest: what it shows, and how it accepts and cancels. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class QuestDetailsScreenTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()

  @get:Rule val compose = createComposeRule()

  private var backs = 0
  private var accepts = 0
  private var cancels = 0
  private val proofsOpened = mutableListOf<String>()
  private var photoRetries = 0

  private fun quest(
      description: String = "Spot the ceramic fox hidden in the café.",
      requirements: String = "Show the photo at the counter.",
      proofType: ProofType = ProofType.PHOTO,
      minPartySize: Int = 1,
      exactPartySize: Boolean = false,
      radiusMeters: Int = 80,
      reward: Reward? = Reward.FreeItem("croissant", specifics = "Plain or almond"),
  ) =
      VenuePageQuest(
          questId = QUEST,
          title = "Find the hidden fox",
          description = description,
          requirements = requirements,
          proofType = proofType,
          minPartySize = minPartySize,
          reward = reward,
          exactPartySize = exactPartySize,
          radiusMeters = radiusMeters,
      )

  private fun state(quest: VenuePageQuest) =
      VenuePageUiState(
          status = VenuePageStatus.LOADED,
          venueName = "Café Lumen",
          avatar = VenueAvatar.Initials("CL"),
          address = "Rue du Pont 1",
          quests = listOf(quest),
          selectedQuestId = quest.questId,
          detailQuestId = quest.questId,
      )

  private fun accepted(quest: VenuePageQuest, party: Int = 1) =
      state(quest)
          .copy(
              acceptedParties = mapOf(QUEST to party),
              reservationIds = mapOf(QUEST to "r"),
              leavesParties = mapOf("r" to false),
          )

  private fun show(
      quest: VenuePageQuest = quest(),
      state: VenuePageUiState = state(quest),
      showOfflineBanner: Boolean = false,
  ) {
    compose.setContent {
      AroundAppTheme {
        QuestDetailsScreen(
            state,
            quest,
            onBack = { backs++ },
            onAccept = { accepts++ },
            onCancel = { cancels++ },
            clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
            onSubmitProof = { proofsOpened += it },
            onRetryProofPhoto = { photoRetries++ },
            showOfflineBanner = showOfflineBanner,
        )
      }
    }
    compose.waitForIdle()
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  private fun nodes(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true)

  @Test
  fun showsTheVenueAndTheWholeQuest() {
    show()

    node(C.Tag.QUEST_DETAIL_VENUE_NAME).assertTextEquals("Café Lumen")
    node(C.Tag.QUEST_DETAIL_VENUE_ADDRESS).assertTextEquals("Rue du Pont 1")
    node(C.Tag.QUEST_DETAIL_TITLE).assertTextEquals("Find the hidden fox")
    node(C.Tag.QUEST_DETAIL_DESCRIPTION)
        .assertTextEquals("Spot the ceramic fox hidden in the café.")
    node(C.Tag.QUEST_DETAIL_REQUIREMENTS).assertTextEquals("Show the photo at the counter.")
    node(C.Tag.QUEST_DETAIL_PROOF).assertTextEquals("A photo")
    node(C.Tag.QUEST_DETAIL_REWARD_DETAILS).assertTextEquals("Plain or almond")
    assertEquals(2, nodes(C.Tag.QUEST_CHIP_REWARD).fetchSemanticsNodes().size)
  }

  @Test
  fun aVenueWithoutAnAddressLeavesItOut() {
    val quest = quest()
    show(quest, state(quest).copy(address = null))

    node(C.Tag.QUEST_DETAIL_VENUE_ADDRESS).assertDoesNotExist()
  }

  @Test
  fun aLongDescriptionIsShownWholeAndTheRestCanBeScrolledTo() {
    val description = "A long hunt through the café. ".repeat(40).trim()
    show(quest(description = description))

    node(C.Tag.QUEST_DETAIL_DESCRIPTION).assertTextEquals(description)
    listOf(
            C.Tag.QUEST_DETAIL_REQUIREMENTS,
            C.Tag.QUEST_DETAIL_REWARD_DETAILS,
            C.Tag.QUEST_DETAIL_PROOF,
            C.Tag.QUEST_DETAIL_RADIUS_NOTE,
        )
        .forEach { node(it).performScrollTo().assertIsDisplayed() }
  }

  @Test
  fun aLongOtherRewardIsShownWhole() {
    val reward = "A guided tour of the roastery, with a tasting of three single-origin coffees"
    show(quest(reward = Reward.Other(reward)))

    node(C.Tag.QUEST_DETAIL_REWARD_DETAILS).assertTextEquals(reward)
  }

  @Test
  fun aTextProofAsksForATextAnswer() {
    show(quest(proofType = ProofType.TEXT))

    node(C.Tag.QUEST_DETAIL_PROOF).assertTextEquals("A text answer")
  }

  @Test
  fun aDiscountShowsItsSpecifics() {
    show(quest(reward = Reward.Discount(10.0, DiscountUnit.PERCENT, specifics = "Hot drinks")))

    node(C.Tag.QUEST_DETAIL_REWARD_DETAILS).assertTextEquals("Hot drinks")
  }

  @Test
  fun anExpiringRewardSaysUntilWhen() {
    val expiresAt = Instant.parse("2026-12-31T12:00:00Z").toEpochMilli()
    show(quest(reward = Reward.FreeItem("croissant", specifics = null, expiresAt = expiresAt)))

    node(C.Tag.QUEST_DETAIL_REWARD_EXPIRY).assertTextEquals("Valid until Dec 31, 2026")
  }

  @Test
  fun aRewardThatNeverExpiresSaysNothingAboutIt() {
    show()

    node(C.Tag.QUEST_DETAIL_REWARD_EXPIRY).assertDoesNotExist()
  }

  @Test
  fun anAtLeastPartyWelcomesBiggerGroups() {
    show(quest(minPartySize = 3))

    node(C.Tag.QUEST_CHIP_PARTY).assertTextEquals("Groups of 3+")
    node(C.Tag.QUEST_DETAIL_PARTY_RULE).assertTextEquals("At least 3 per visit")
    node(C.Tag.QUEST_DETAIL_PARTY_BIGGER).assertTextEquals("Bigger groups welcome")
  }

  @Test
  fun anExactPartySaysSoAndDoesNotWelcomeBiggerGroups() {
    show(quest(minPartySize = 3, exactPartySize = true))

    node(C.Tag.QUEST_CHIP_PARTY).assertTextEquals("Groups of 3")
    node(C.Tag.QUEST_DETAIL_PARTY_RULE).assertTextEquals("Exactly 3 per visit")
    node(C.Tag.QUEST_DETAIL_PARTY_BIGGER).assertDoesNotExist()
  }

  @Test
  fun beforeAcceptingEverySeatIsEmpty() {
    show(quest(minPartySize = 4))

    node(C.Tag.QUEST_DETAIL_PARTY_JOINED).assertTextEquals("0 of 4 joined")
    compose.onNodeWithText("ME").assertDoesNotExist()
    assertEquals(4, nodes(C.Tag.QUEST_DETAIL_SEAT_EMPTY).fetchSemanticsNodes().size)
  }

  @Test
  fun aSoloQuestBeforeAcceptingHasItsOneSeatEmpty() {
    show(quest(minPartySize = 1))

    node(C.Tag.QUEST_DETAIL_PARTY_JOINED).assertTextEquals("0 of 1 joined")
    compose.onNodeWithText("ME").assertDoesNotExist()
    assertEquals(1, nodes(C.Tag.QUEST_DETAIL_SEAT_EMPTY).fetchSemanticsNodes().size)
  }

  @Test
  fun afterAcceptingTheExplorerTakesTheFirstSeat() {
    val quest = quest(minPartySize = 4)
    show(quest, accepted(quest))

    node(C.Tag.QUEST_DETAIL_PARTY_JOINED).assertTextEquals("1 of 4 joined")
    compose.onNodeWithText("ME").assertExists()
    assertEquals(3, nodes(C.Tag.QUEST_DETAIL_SEAT_EMPTY).fetchSemanticsNodes().size)
  }

  @Test
  fun joinedMembersTakeTheirSeats() {
    val quest = quest(minPartySize = 4)
    show(quest, accepted(quest, party = 3))

    node(C.Tag.QUEST_DETAIL_PARTY_JOINED).assertTextEquals("3 of 4 joined")
    assertEquals(1, nodes(C.Tag.QUEST_DETAIL_SEAT_EMPTY).fetchSemanticsNodes().size)
  }

  @Test
  fun aBiggerPartyThanTheMinimumHasASeatForEveryone() {
    val quest = quest(minPartySize = 2)
    show(quest, accepted(quest, party = 3))

    node(C.Tag.QUEST_DETAIL_PARTY_JOINED).assertTextEquals("3 of 3 joined")
    node(C.Tag.QUEST_DETAIL_SEAT_EMPTY).assertDoesNotExist()
  }

  @Test
  fun showsTheUnlockRadiusOnAMapAroundTheVenue() {
    val quest = quest()
    show(quest, state(quest).copy(venueLocation = Location(46.52, 6.63)))

    node(C.Tag.QUEST_DETAIL_RADIUS).assertTextEquals("80 m")
    node(C.Tag.QUEST_DETAIL_RADIUS_MAP)
        .assertContentDescriptionEquals("Map of the 80 m unlock radius around Café Lumen")
    node(C.Tag.QUEST_DETAIL_RADIUS_NOTE)
        .assertTextEquals("Café Lumen asks for your proof from inside this radius.")
  }

  @Test
  fun aQuestWithItsOwnLocationHasItsMapEvenWithoutTheVenues() {
    val quest = quest().copy(location = Location(46.5191, 6.5668))
    show(quest, state(quest))

    node(C.Tag.QUEST_DETAIL_RADIUS_MAP).assertExists()
  }

  // #1070: TalkBack said the radius was around the venue, wherever the quest was
  @Test
  fun aQuestSomewhereElseHasItsMapReadOutAsAroundItsOwnPin() {
    val quest = quest().copy(location = Location(46.5191, 6.5668))
    show(quest, state(quest).copy(venueLocation = Location(46.52, 6.63)))

    node(C.Tag.QUEST_DETAIL_RADIUS_MAP)
        .assertContentDescriptionEquals("Map of the 80 m unlock radius around the quest's pin")
  }

  @Test
  fun aVenueWithoutALocationKeepsTheRadiusButHasNoMap() {
    show()

    node(C.Tag.QUEST_DETAIL_RADIUS).assertTextEquals("80 m")
    node(C.Tag.QUEST_DETAIL_RADIUS_MAP).assertDoesNotExist()
  }

  @Test
  fun blankPartsAreLeftOut() {
    show(quest(description = " ", requirements = "", reward = null))

    node(C.Tag.QUEST_DETAIL_TITLE).assertIsDisplayed()
    node(C.Tag.QUEST_DETAIL_PROOF).performScrollTo().assertIsDisplayed()
    listOf(
            C.Tag.QUEST_DETAIL_DESCRIPTION,
            C.Tag.QUEST_DETAIL_REQUIREMENTS,
            C.Tag.QUEST_DETAIL_REWARD_DETAILS,
            C.Tag.QUEST_DETAIL_REWARD_EXPIRY,
            C.Tag.QUEST_CHIP_REWARD,
        )
        .forEach { node(it).assertDoesNotExist() }
  }

  @Test
  fun theBackArrowGoesBack() {
    show()

    node(C.Tag.VENUE_PAGE_BACK).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun systemBackGoesBack() {
    show()

    Espresso.pressBack()
    compose.waitForIdle()

    assertEquals(1, backs)
  }

  @Test
  fun theBarAcceptsTheQuest() {
    show()

    node(C.Tag.ACCEPT_QUEST_BUTTON).performClick()

    assertEquals(1, accepts)
  }

  @Test
  fun aQuestNotAcceptedHasNothingToCancel() {
    show()

    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  @Test
  fun withoutTheExplorersMembershipThereIsNothingToCancelOrLeave() {
    val quest = quest()
    show(quest, accepted(quest).copy(leavesParties = emptyMap()))

    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  @Test
  fun cancellingAsksFirstAndKeepingItChangesNothing() {
    val quest = quest()
    show(quest, accepted(quest))

    node(C.Tag.CANCEL_RESERVATION).performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertIsDisplayed()
    compose.onNodeWithText("Keep it").performClick()

    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertDoesNotExist()
    assertEquals(0, cancels)
  }

  @Test
  fun offlineOneCardSaysCancellingNeedsAConnection() {
    val quest = quest()
    show(quest, accepted(quest).copy(offline = true), showOfflineBanner = true)

    nodes(C.Tag.OFFLINE_HINT).assertCountEquals(1)
    node(C.Tag.OFFLINE_BANNER).assertDoesNotExist()
    compose
        .onNodeWithText(app.getString(R.string.offline_cancel_needs_connection))
        .assertIsDisplayed()
    node(C.Tag.CANCEL_RESERVATION).assertIsNotEnabled()
  }

  @Test
  fun offlineAMemberIsToldLeavingNeedsAConnection() {
    val quest = quest()
    show(quest, accepted(quest).copy(offline = true, leavesParties = mapOf("r" to true)))

    compose
        .onNodeWithText(app.getString(R.string.offline_leave_needs_connection))
        .assertIsDisplayed()
  }

  @Test
  fun offlineWithNothingToCancelShowsTheAppWideBanner() {
    show(state = state(quest()).copy(offline = true), showOfflineBanner = true)

    node(C.Tag.OFFLINE_BANNER).assertIsDisplayed()
  }

  // Without the explorer's membership there is no button, so no hint about it either
  @Test
  fun offlineWithoutTheExplorersMembershipShowsTheAppWideBanner() {
    val quest = quest()
    show(
        quest,
        accepted(quest).copy(offline = true, leavesParties = emptyMap()),
        showOfflineBanner = true,
    )

    node(C.Tag.OFFLINE_BANNER).assertIsDisplayed()
    node(C.Tag.OFFLINE_HINT).assertDoesNotExist()
  }

  // Figma's "Quest details · submit proof": the venue approved, so the bar sends the proof
  @Test
  fun anApprovedReservationOffersToSubmitTheProof() {
    val quest = quest()
    show(quest, accepted(quest).copy(approvedIds = setOf("r")))

    node(C.Tag.ACCEPT_QUEST_BUTTON).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.SUBMIT_PROOF_BUTTON).assertTextEquals("Submit proof").performClick()

    assertEquals(listOf("r"), proofsOpened)
    // Cancelling stays possible under it
    node(C.Tag.CANCEL_RESERVATION).assertIsDisplayed()
  }

  /** The approved reservation of [quest], with its proof at [status]. */
  private fun withProof(
      quest: VenuePageQuest,
      status: CompletionStatus,
      rejectReason: String? = null,
      pendingWrite: Boolean = false,
      proof: Proof = Proof.Photo(TEST_PROOF_PHOTO),
  ) =
      accepted(quest)
          .copy(
              approvedIds = setOf("r"),
              completions =
                  mapOf(
                      "r" to
                          Completion(
                              id = "proof",
                              reservationId = "r",
                              venueId = "venue",
                              explorerUid = "explorer",
                              proof = proof,
                              status = status,
                              rejectReason = rejectReason,
                              submittedAt = 0L,
                              pendingWrite = pendingWrite,
                          )
                  ),
          )

  // #555: every member sees what the party sent, not only where it stands
  @Test
  fun aWrittenProofShowsItsAnswer() {
    val quest = quest(proofType = ProofType.TEXT)
    show(quest, withProof(quest, CompletionStatus.PENDING, proof = Proof.Text(ANSWER)))

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_ANSWER).performScrollTo().assertTextEquals(ANSWER)
    compose
        .onNodeWithText(app.getString(R.string.quest_detail_sent_proof).uppercase())
        .assertIsDisplayed()
  }

  @Test
  // Native graphics, so the photo can be a real ImageBitmap
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aProofPhotoShowsOnceDownloaded() {
    val quest = quest()
    val photo = ImageBitmap(4, 3)
    show(
        quest,
        withProof(quest, CompletionStatus.APPROVED)
            .copy(proofPhotos = mapOf(TEST_PROOF_PHOTO to photo)),
    )

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO).performScrollTo().assertIsDisplayed()
    node(C.Tag.QUEST_DETAIL_SENT_PROOF_LOADING).assertDoesNotExist()
  }

  @Test
  // Native graphics, so the photo can be a real ImageBitmap
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun tappingTheProofPhotoOpensItFullScreen() {
    val quest = quest()
    show(
        quest,
        withProof(quest, CompletionStatus.PENDING)
            .copy(proofPhotos = mapOf(TEST_PROOF_PHOTO to ImageBitmap(4, 3))),
    )

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO).performScrollTo().performClick()

    node(C.Tag.PROOF_VIEWER_TITLE).assertTextEquals(quest.title)
  }

  @Test
  fun aProofPhotoStillDownloadingShowsASpinner() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING))

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_LOADING).performScrollTo().assertIsDisplayed()
    node(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO).assertDoesNotExist()
    node(C.Tag.QUEST_DETAIL_SENT_PROOF_RETRY).assertDoesNotExist()
  }

  @Test
  fun aProofPhotoThatFailedOffersToTryAgain() {
    val quest = quest()
    show(
        quest,
        withProof(quest, CompletionStatus.PENDING)
            .copy(failedProofPhotos = setOf(TEST_PROOF_PHOTO)),
    )

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_FAILED)
        .performScrollTo()
        .assertTextEquals(app.getString(R.string.quest_detail_sent_proof_photo_failed))
    // The merged tree, where the button holds its label
    compose
        .onNodeWithTag(C.Tag.QUEST_DETAIL_SENT_PROOF_RETRY)
        .assertTextEquals(app.getString(R.string.try_again))
        .performClick()

    assertEquals(1, photoRetries)
    node(C.Tag.QUEST_DETAIL_SENT_PROOF_LOADING).assertDoesNotExist()
  }

  // "Matches Figma in light and dark": the photo shows in the dark theme too
  @Test
  @Config(qualifiers = "+night")
  // Native graphics, so the photo can be a real ImageBitmap
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aProofPhotoShowsInTheDarkTheme() {
    val quest = quest()
    show(
        quest,
        withProof(quest, CompletionStatus.PENDING)
            .copy(proofPhotos = mapOf(TEST_PROOF_PHOTO to ImageBitmap(4, 3))),
    )

    node(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO).performScrollTo().assertIsDisplayed()
  }

  private fun assertNoProofButtons() {
    node(C.Tag.SUBMIT_PROOF_BUTTON).assertDoesNotExist()
    node(C.Tag.ACCEPT_QUEST_BUTTON).assertDoesNotExist()
  }

  @Test
  fun withoutAProofThereIsNoStatusCard() {
    val quest = quest()
    show(quest, accepted(quest).copy(approvedIds = setOf("r")))

    node(C.Tag.QUEST_DETAIL_PROOF_STATUS).assertDoesNotExist()
  }

  // Figma's "Quest details · state · pending", with "Send new proof" to fix a blurry photo or a
  // typo
  @Test
  fun aSentProofSaysTheVenueIsCheckingItAndCanBeSentAgain() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING))

    node(C.Tag.QUEST_DETAIL_PROOF_STATUS).assertIsDisplayed()
    compose.onNodeWithText("PENDING").assertIsDisplayed()
    compose.onNodeWithText("Proof sent").assertIsDisplayed()
    compose
        .onNodeWithText("Café Lumen is checking it, usually within a few minutes.")
        .assertIsDisplayed()
    assertNoProofButtons()
    compose
        .onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON)
        .assertTextEquals("Send new proof")
        .assertIsEnabled()
        .performClick()
    assertEquals(listOf("r"), proofsOpened)
  }

  @Test
  fun aProofTheServerHasntConfirmedSaysItWaitsToSend() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING, pendingWrite = true))

    compose.onNodeWithText(app.getString(R.string.waiting_to_send)).assertIsDisplayed()
    compose.onNodeWithText(app.getString(R.string.waiting_to_send_note)).assertIsDisplayed()
    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_title))
        .assertDoesNotExist()
  }

  // Figma's "Quest details · proof sent by a member"
  @Test
  fun aProofAnotherMemberSentNamesThemAndSaysAnyoneCanSendANewOne() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING).withSender(ProofSender("Lea")))

    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_title_by, "Lea"))
        .assertIsDisplayed()
    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_text_by, "Café Lumen"))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsEnabled()
  }

  // Unnamed while their profile can't be read: the proof is still the party's, and still says so
  @Test
  fun aProofFromAMemberWithoutAProfileSaysItWasSentWithoutAName() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING).withSender(ProofSender(null)))

    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_title))
        .assertIsDisplayed()
    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_text_by, "Café Lumen"))
        .assertIsDisplayed()
  }

  // Only a waiting proof names its sender, as Figma draws: the answer is the party's either way
  @Test
  fun anAnsweredProofAnotherMemberSentReadsAsTheParty() {
    val quest = quest()
    show(
        quest,
        withProof(quest, CompletionStatus.REJECTED, "Blurry").withSender(ProofSender("Lea")),
    )

    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_rejected_title))
        .assertIsDisplayed()
    compose.onNodeWithText("Blurry").assertIsDisplayed()
    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_title_by, "Lea"))
        .assertDoesNotExist()
  }

  private fun VenuePageUiState.withSender(sender: ProofSender) =
      copy(proofSenders = mapOf("r" to sender))

  // Figma's "Quest details · state · accepted", without "Show my reward", which no issue asks for
  @Test
  fun anApprovedProofSaysTheQuestIsComplete() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.APPROVED))

    compose.onNodeWithText("COMPLETED").assertIsDisplayed()
    compose.onNodeWithText("Quest complete!").assertIsDisplayed()
    compose
        .onNodeWithText(
            "Café Lumen approved your proof. Show this at the counter to get your reward: " +
                "Free croissant."
        )
        .assertIsDisplayed()
    assertNoProofButtons()
    node(C.Tag.SEND_NEW_PROOF_BUTTON).assertDoesNotExist()
  }

  // #1068: it said a reward was ready even when the quest had none
  @Test
  fun anApprovedProofOfAQuestWithoutARewardDoesntMentionOne() {
    val quest = quest(reward = null)
    show(quest, withProof(quest, CompletionStatus.APPROVED))

    compose.onNodeWithText("Café Lumen approved your proof.").assertIsDisplayed()
  }

  @Test
  fun anApprovedProofDoesntSendTheExplorerForAnExpiredReward() {
    // The screen's clock is at the epoch, so the reward has just expired
    val quest = quest(reward = Reward.FreeItem("croissant", specifics = null, expiresAt = 0L))
    show(quest, withProof(quest, CompletionStatus.APPROVED))

    compose.onNodeWithText("Café Lumen approved your proof.").assertIsDisplayed()
  }

  @Test
  fun anApprovedProofDoesntDoubleTheFullStopOfAVenuesOwnReward() {
    val quest = quest(reward = Reward.Other("A tour of the kitchen!"))
    show(quest, withProof(quest, CompletionStatus.APPROVED))

    compose
        .onNodeWithText(
            "Café Lumen approved your proof. Show this at the counter to get your reward: " +
                "A tour of the kitchen!"
        )
        .assertIsDisplayed()
  }

  // #1067: the details went on asking for a proof after the venue approved it
  @Test
  fun anApprovedProofIsNotAskedForAgain() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.APPROVED))

    node(C.Tag.QUEST_DETAIL_PROOF).assertDoesNotExist()
    compose
        .onNodeWithText("The venue checks it, usually within a few minutes.")
        .assertDoesNotExist()
    // The radius only said where to send the proof from
    node(C.Tag.QUEST_DETAIL_RADIUS).assertDoesNotExist()
    node(C.Tag.QUEST_DETAIL_RADIUS_NOTE).assertDoesNotExist()
  }

  @Test
  fun aWaitingProofStillSaysWhatTheQuestAsksFor() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING))

    node(C.Tag.QUEST_DETAIL_PROOF).assertExists()
    node(C.Tag.QUEST_DETAIL_RADIUS_NOTE).assertExists()
  }

  // Figma's "Quest details · state · rejected"
  @Test
  fun aRejectedProofShowsTheReasonAndANewProofButtonThatOpensTheForm() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.REJECTED, "Too dark to see the drink."))

    compose.onNodeWithText("REJECTED").assertIsDisplayed()
    compose.onNodeWithText("Proof not approved").assertIsDisplayed()
    compose.onNodeWithText("Too dark to see the drink.").assertIsDisplayed()
    assertNoProofButtons()
    compose
        .onNodeWithTag(C.Tag.SEND_NEW_PROOF_BUTTON)
        .assertTextEquals("Send new proof")
        .assertIsEnabled()
        .performClick()
    assertEquals(listOf("r"), proofsOpened)
  }

  @Test
  fun aSentProofKeepsItsNewProofButtonOnceTheReservationCantBeCancelled() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING).copy(acceptAvailable = false))

    node(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsDisplayed()
    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  @Test
  fun aRejectedProofKeepsItsBarOnceTheReservationCantBeCancelled() {
    val quest = quest()
    show(
        quest,
        withProof(quest, CompletionStatus.REJECTED, "Too dark").copy(acceptAvailable = false),
    )

    node(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsDisplayed()
    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  // As on the Quests tab: once the proof is sent, the quest is done on the explorer's side
  @Test
  fun aSentProofCanNoLongerBeCancelled() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.PENDING))

    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  @Test
  fun aRejectedProofKeepsSendingANewOneButNotCancelling() {
    val quest = quest()
    show(quest, withProof(quest, CompletionStatus.REJECTED, "Too dark"))

    node(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsDisplayed()
    node(C.Tag.CANCEL_RESERVATION).assertDoesNotExist()
  }

  @Test
  fun aReservationTheVenueHasntApprovedOffersNoProof() {
    val quest = quest()
    show(quest, accepted(quest))

    node(C.Tag.SUBMIT_PROOF_BUTTON).assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON)
        .assertTextEquals("Accepted, waiting for the venue")
  }

  @Test
  fun confirmingCancels() {
    val quest = quest()
    show(quest, accepted(quest))

    node(C.Tag.CANCEL_RESERVATION).performClick()
    compose
        .onNodeWithText(
            "Café Lumen will see it cancelled. To go after all, accept the quest again."
        )
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    assertEquals(1, cancels)
  }

  @Test
  fun whileCancellingTheButtonIsDisabled() {
    val quest = quest()
    show(quest, accepted(quest).copy(cancellingIds = setOf("r")))

    node(C.Tag.CANCEL_RESERVATION).assertIsNotEnabled()
    compose.onNodeWithText("Cancelling…").assertExists()
  }

  @Test
  fun afterAFailureTheButtonRetriesAtOnce() {
    val quest = quest()
    show(quest, accepted(quest).copy(failedCancelIds = setOf("r")))

    node(C.Tag.CANCEL_RESERVATION_FAILED).assertIsDisplayed()
    node(C.Tag.CANCEL_RESERVATION).performClick()

    assertEquals(1, cancels)
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertDoesNotExist()
  }

  @Test
  fun rewardDetailsAreWhatTheChipCannotFit() {
    assertEquals("Oat milk", rewardDetails(Reward.FreeItem("latte", "Oat milk")))
    assertEquals("Pastries", rewardDetails(Reward.Discount(5.0, DiscountUnit.CHF, "Pastries")))
    assertNull(rewardDetails(Reward.FreeItem("latte", " ")))
    assertNull(rewardDetails(Reward.Discount(5.0, DiscountUnit.CHF, null)))
    assertEquals("A tour", rewardDetails(Reward.Other("A tour")))
    assertNull(rewardDetails(Reward.Other(" ")))
    assertNull(rewardDetails(null))
  }

  @Test
  fun thePreviewShowsAQuest() {
    compose.setContent { QuestDetailsPreview() }

    node(C.Tag.QUEST_DETAIL_TITLE).assertTextEquals("Find the hidden fox")
    node(C.Tag.QUEST_DETAIL_PARTY_RULE).assertTextEquals("At least 4 per visit")
  }

  @Test
  fun theRejectedPreviewShowsTheStatusCard() {
    compose.setContent { QuestDetailsRejectedPreview() }

    node(C.Tag.QUEST_DETAIL_PROOF_STATUS).assertIsDisplayed()
    node(C.Tag.SEND_NEW_PROOF_BUTTON).assertIsDisplayed()
  }

  @Test
  // Native graphics, so the photo can be a real ImageBitmap
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theSentByAMemberPreviewNamesTheSender() {
    compose.setContent { QuestDetailsSentByMemberPreview() }

    compose
        .onNodeWithText(app.getString(R.string.quest_detail_proof_pending_title_by, "Lea"))
        .assertIsDisplayed()
    node(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO).performScrollTo().assertIsDisplayed()
  }

  private companion object {
    const val QUEST = "fox"
    const val ANSWER = "The fox is behind the till"
  }
}
