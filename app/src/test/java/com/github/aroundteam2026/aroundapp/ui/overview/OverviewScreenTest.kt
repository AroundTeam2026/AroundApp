// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.overview.testOverviewRow as row
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LANDSCAPE_PHONE
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w413dp-h917dp-mdpi")
class OverviewScreenTest {
  @get:Rule val compose = createComposeRule()

  private val app = ApplicationProvider.getApplicationContext<Application>()

  private val opened = mutableListOf<Pair<String, String>>()
  private var retries = 0
  private var joinParty = 0
  private val cancelled = mutableListOf<String>()
  private val newProofs = mutableListOf<Pair<String, String>>()
  private val retriedProofs = mutableListOf<String>()

  private fun show(state: OverviewUiState, showOfflineBanner: Boolean = false) {
    compose.setContent {
      AroundAppTheme {
        OverviewContent(
            state,
            onOpenQuest = { venueId, questId -> opened += venueId to questId },
            onRetry = { retries++ },
            onCancel = { cancelled += it },
            onJoinParty = { joinParty++ },
            onSendNewProof = { reservationId, venueName ->
              newProofs += reservationId to venueName
            },
            clock = CLOCK,
            showOfflineBanner = showOfflineBanner,
            onRetryProof = { retriedProofs += it },
        )
      }
    }
  }

  private fun loaded(vararg rows: OverviewRow) =
      OverviewUiState(OverviewStatus.LOADED, rows.toList())

  @Test
  fun offlineBannerAppearsBelowTheQuestsTitle() {
    show(loaded(), showOfflineBanner = true)

    val titleBottom = compose.onNodeWithTag(C.Tag.OVERVIEW_TITLE).getUnclippedBoundsInRoot().bottom
    val bannerTop = compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).getUnclippedBoundsInRoot().top
    assertTrue(bannerTop >= titleBottom)
  }

  @Test
  fun everyStateOfTheOverviewOffersJoiningAParty() {
    val states =
        listOf(
            OverviewUiState(),
            OverviewUiState(OverviewStatus.FAILED),
            loaded(),
            loaded(row(RESERVATION_ID)),
        )
    var current by mutableStateOf(states.first())
    compose.setContent {
      AroundAppTheme {
        OverviewContent(current, { _, _ -> }, {}, {}, {}, { _, _ -> }, clock = CLOCK)
      }
    }

    for (shown in states) {
      current = shown
      compose.waitForIdle()
      compose.onNodeWithTag(C.Tag.OVERVIEW_JOIN_PARTY).assertIsDisplayed()
      compose.onNodeWithText(app.getString(R.string.overview_join_party)).assertIsDisplayed()
    }
  }

  @Test
  fun theJoinAPartyButtonCallsOnJoinParty() {
    show(loaded())

    compose.onNodeWithTag(C.Tag.OVERVIEW_JOIN_PARTY).performClick()

    assertEquals(1, joinParty)
  }

  @Test
  fun loadingShowsTheHeaderTitleAndASpinner() {
    show(OverviewUiState())

    compose.onNodeWithTag(C.Tag.AROUND_HEADER).assertIsDisplayed()
    compose.onNodeWithContentDescription("Around").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.OVERVIEW_TITLE).assertTextEquals("My quests")
    compose.onNodeWithTag(C.Tag.OVERVIEW_COUNT).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.OVERVIEW_LOADING).assertIsDisplayed()
    listOf(C.Tag.OVERVIEW_LIST, C.Tag.OVERVIEW_EMPTY, C.Tag.OVERVIEW_FAILED).forEach {
      compose.onNodeWithTag(it).assertDoesNotExist()
    }
  }

  @Test
  @Config(qualifiers = "en-$LANDSCAPE_PHONE")
  fun inLandscapeUnderATutorialsBannerTheEmptyStatesTextIsShown() {
    compose.setContent {
      AroundAppTheme {
        // What a tutorial's banner and the bars leave the tab
        Box(Modifier.height(240.dp)) {
          OverviewContent(loaded(), { _, _ -> }, {}, {}, {}, { _, _ -> }, clock = CLOCK)
        }
      }
    }

    for (text in listOf(R.string.overview_empty_title, R.string.overview_empty_body)) {
      compose.onNodeWithText(app.getString(text)).performScrollTo().assertIsDisplayed()
    }
  }

  @Test
  fun noAcceptedQuestShowsTheEmptyState() {
    show(loaded())

    compose.onNodeWithTag(C.Tag.OVERVIEW_EMPTY).assertIsDisplayed()
    compose.onNode(hasText("No quests to do")).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.OVERVIEW_COUNT).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.OVERVIEW_LIST).assertDoesNotExist()
  }

  // The history lists the completed quests, so the tab keeps what is still to do (#944)
  @Test
  fun completedQuestsAreNeitherListedNorCounted() {
    show(loaded(row(id = "todo"), row(id = "done", status = OverviewRowStatus.COMPLETED)))

    compose.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_todo").assertIsDisplayed()
    compose.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_done").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.OVERVIEW_COUNT).assertTextEquals("1 accepted")
  }

  @Test
  fun onlyCompletedQuestsShowTheEmptyState() {
    show(loaded(row(id = "done", status = OverviewRowStatus.COMPLETED)))

    compose.onNodeWithTag(C.Tag.OVERVIEW_EMPTY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.OVERVIEW_COUNT).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.OVERVIEW_LIST).assertDoesNotExist()
  }

  @Test
  fun aFailureShowsRetry() {
    show(OverviewUiState(OverviewStatus.FAILED))

    compose.onNodeWithTag(C.Tag.OVERVIEW_FAILED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.OVERVIEW_RETRY).performClick()

    assertEquals(1, retries)
    compose.onNodeWithTag(C.Tag.OVERVIEW_LIST).assertDoesNotExist()
  }

  @Test
  fun theCountSaysHowManyQuestsAreAccepted() {
    show(loaded(row(), row(id = "reservation-2")))

    compose.onNodeWithTag(C.Tag.OVERVIEW_COUNT).assertTextEquals("2 accepted")
  }

  @Test
  fun tappingARowOpensItsQuestAtItsVenue() {
    show(loaded(row(), row(id = "reservation-2", venueId = "bakery", questId = "croissant")))

    compose.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_reservation-2").performClick()

    assertEquals(listOf("bakery" to "croissant"), opened)
  }

  // Once the proof is sent, the quest is done on the explorer's side
  @Test
  fun onlyCardsWithoutAProofCanBeCancelled() {
    show(
        loaded(
            row(id = "approved", status = OverviewRowStatus.APPROVED),
            row(id = "queued", status = OverviewRowStatus.UPLOAD_WAITING),
            row(id = "sent", status = OverviewRowStatus.PROOF_SENT),
            row(id = "rejected", status = OverviewRowStatus.PROOF_REJECTED),
        )
    )

    // A queued proof isn't sent yet, so its card can still be cancelled
    listOf("approved", "queued").forEach { buttonOf(C.Tag.CANCEL_RESERVATION, it).assertExists() }
    listOf("sent", "rejected").forEach {
      buttonOf(C.Tag.CANCEL_RESERVATION, it).assertDoesNotExist()
    }
  }

  // Without the explorer's membership, neither cancelling nor leaving is known to be safe
  @Test
  fun aCardWhoseLeaveIsUnknownCannotBeCancelled() {
    show(loaded(row(id = "known"), row(id = "unknown").copy(leave = null)))

    buttonOf(C.Tag.CANCEL_RESERVATION, "known").assertExists()
    buttonOf(C.Tag.CANCEL_RESERVATION, "unknown").assertDoesNotExist()
  }

  // Until the venue approves a proof, the party can send a new one, as in the Figma frame
  @Test
  fun aProofSentOrRejectedCanBeSentAgain() {
    show(
        loaded(
            row(id = "sent", status = OverviewRowStatus.PROOF_SENT),
            row(id = "rejected", status = OverviewRowStatus.PROOF_REJECTED),
        )
    )

    listOf("sent", "rejected").forEach {
      buttonOf(C.Tag.OVERVIEW_SEND_NEW_PROOF, it).assertExists()
    }
  }

  @Test
  fun aCardWithoutAProofHasNoNewProofButton() {
    show(
        loaded(
            row(id = "waiting", status = OverviewRowStatus.WAITING),
            row(id = "approved", status = OverviewRowStatus.APPROVED),
            row(id = "queued", status = OverviewRowStatus.UPLOAD_WAITING),
        )
    )

    listOf("waiting", "approved", "queued").forEach {
      buttonOf(C.Tag.OVERVIEW_SEND_NEW_PROOF, it).assertDoesNotExist()
    }
  }

  @Test
  fun theNewProofButtonOpensTheProofFormOfItsReservationNotItsQuest() {
    show(
        loaded(
            row(id = "sent", status = OverviewRowStatus.PROOF_SENT),
            row(id = "rejected", status = OverviewRowStatus.PROOF_REJECTED),
        )
    )

    buttonOf(C.Tag.OVERVIEW_SEND_NEW_PROOF, "rejected").performClick()
    buttonOf(C.Tag.OVERVIEW_SEND_NEW_PROOF, "sent").performClick()

    assertEquals(listOf("rejected" to "Café Lumen", "sent" to "Café Lumen"), newProofs)
    assertEquals(emptyList<Pair<String, String>>(), opened)
  }

  // #624: only a failure a retry can get past offers "Try again"; every unsent proof can be
  // replaced
  @Test
  fun aProofNotSentIsTriedAgainOnlyIfItCanPass() {
    show(
        loaded(
            row(id = "weak", status = OverviewRowStatus.PROOF_NOT_SENT)
                .copy(proofFailure = UploadFailure.RETRYABLE),
            row(id = "gone", status = OverviewRowStatus.PROOF_NOT_SENT)
                .copy(proofFailure = UploadFailure.PHOTO_MISSING),
        )
    )

    // Not sent, the proof is newer than any the venue has, so the card can be cancelled
    listOf("weak", "gone").forEach {
      buttonOf(C.Tag.OVERVIEW_SEND_NEW_PROOF, it).assertExists()
      buttonOf(C.Tag.CANCEL_RESERVATION, it).assertExists()
    }
    buttonOf(C.Tag.OVERVIEW_RETRY_PROOF, "gone").assertDoesNotExist()
    buttonOf(C.Tag.OVERVIEW_RETRY_PROOF, "weak").performClick()

    assertEquals(listOf("weak"), retriedProofs)
    assertEquals(emptyList<Pair<String, String>>(), opened)
  }

  @Test
  fun confirmingACancelCancelsThatCardsReservation() {
    show(loaded(row(), row(id = "reservation-2", venueId = "bakery")))

    buttonOf(C.Tag.CANCEL_RESERVATION, "reservation-2").performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    assertEquals(listOf("reservation-2"), cancelled)
    assertEquals(emptyList<Pair<String, String>>(), opened)
  }

  @Test
  fun offlineTheCardsShowTheHintAndCannotBeCancelled() {
    show(loaded(row()).copy(offline = true))

    compose
        .onNode(
            hasTestTag(C.Tag.OFFLINE_HINT) and
                hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_$RESERVATION_ID")),
            useUnmergedTree = true,
        )
        .assertIsDisplayed()
    buttonOf(C.Tag.CANCEL_RESERVATION, RESERVATION_ID).assertIsNotEnabled()
  }

  @Test
  fun aCardBeingCancelledHasItsButtonDisabled() {
    show(loaded(row(), row(id = "reservation-2")).copy(cancellingIds = setOf("reservation-2")))

    buttonOf(C.Tag.CANCEL_RESERVATION, "reservation-2").assertIsNotEnabled()
    buttonOf(C.Tag.CANCEL_RESERVATION, RESERVATION_ID).assertIsEnabled()
  }

  @Test
  fun cancellingOnTheScreenCancelsTheReservationAndItsCardLeaves() {
    // One time for both: who joined as the reservation was created is its creator, who can cancel
    // it
    val now = { SLOT }
    val party = FakePartyRepository(now = now)
    val reservations = FakeReservationRepository(now = now, party = party)
    runBlocking {
      reservations.createReservation(
          newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, SLOT),
          "explorer",
      )
    }
    val viewModel =
        OverviewViewModel(
            "explorer",
            reservations,
            FakeQuestRepository(initialQuests = listOf(testQuest(id = "fox", venueId = VENUE_ID))),
            FakeVenueRepository(listOf(testVenue(id = VENUE_ID))),
            party,
            FakeCompletionRepository(),
            FakeUserRepository(),
            FakeConnectivityRepository(),
            FakeProofUploadQueue(),
        )
    compose.setContent {
      AroundAppTheme {
        OverviewScreen(
            viewModel,
            onOpenQuest = { _, _ -> },
            onJoinParty = {},
            onSendNewProof = { _, _ -> },
        )
      }
    }

    compose.onNode(hasTestTag(C.Tag.CANCEL_RESERVATION), useUnmergedTree = true).performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    compose.onNodeWithTag(C.Tag.OVERVIEW_EMPTY).assertIsDisplayed()
  }

  @Test
  fun theScreenShowsWhatItsViewModelLoads() {
    val party = FakePartyRepository()
    val reservations = FakeReservationRepository(party = party)
    runBlocking {
      reservations.createReservation(
          newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, SLOT),
          "explorer",
      )
    }
    val viewModel =
        OverviewViewModel(
            "explorer",
            reservations,
            FakeQuestRepository(initialQuests = listOf(testQuest(id = "fox", venueId = VENUE_ID))),
            FakeVenueRepository(listOf(testVenue(id = VENUE_ID))),
            party,
            FakeCompletionRepository(),
            FakeUserRepository(),
            FakeConnectivityRepository(),
            FakeProofUploadQueue(),
        )
    compose.setContent {
      AroundAppTheme {
        OverviewScreen(
            viewModel,
            onOpenQuest = { _, _ -> },
            onJoinParty = {},
            onSendNewProof = { _, _ -> },
        )
      }
    }

    compose.onNodeWithTag(C.Tag.OVERVIEW_LIST).assertIsDisplayed()
    compose
        .onNode(hasTestTag(C.Tag.OVERVIEW_ROW_TITLE), useUnmergedTree = true)
        .assertTextEquals(testQuest(id = "fox").title)
  }

  /**
   * The button tagged [tag] on the card of [reservationId]. Each is a clickable of its own, so the
   * card's merged node leaves it out.
   */
  private fun buttonOf(tag: String, reservationId: String) =
      compose.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_$reservationId")),
          useUnmergedTree = true,
      )

  private companion object {
    /** 15 January 2027, 08:00 UTC. */
    const val SLOT = 1_800_000_000_000L
    val UTC: ZoneOffset = ZoneOffset.UTC
    /** Two hours after [SLOT], the same day. */
    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(SLOT + 2 * 3_600_000L), UTC)
  }
}
