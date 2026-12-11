// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_ALPHABET
import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_LENGTH
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.kaspersky.kaspresso.testcases.api.testcase.TestCase
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the explorer writes as proof while offline. */
private const val ANSWER = "Written on the train, sent at the station"

/**
 * The explorer's main flows offline, through the app as it ships on the Auth and Firestore
 * emulators, against what the README's "Offline mode" promises (#884). Each test loads its screens
 * online first, so Firestore's cache has them, then takes the phone offline with
 * [DeviceConnection].
 *
 * The venue's side, its dashboard and quests, is in [OfflineVenueJourneyTest].
 */
@RunWith(AndroidJUnit4::class)
class OfflineExplorerJourneyTest : TestCase() {
  private val connection = DeviceConnection()
  @get:Rule val e2e = E2eRule(connection)
  private val composeTestRule = e2e.composeTestRule
  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  private val id = UUID.randomUUID()
  private val venueEmail = "venue-$id@around.test"
  private val explorerEmail = "explorer-$id@around.test"
  private val venueName = "Offline venue $id"
  private val questTitle = "Offline quest $id"

  private lateinit var quest: SeededQuest

  /** Puts the device at [HERE] and seeds a venue there with an active quest asking for a text. */
  @Before
  fun seedQuest(): Unit = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) {
      mockDeviceLocation(HERE)
      quest = seedVenueAndQuest(seedApp(), venueEmail, venueName, questTitle, HERE, ProofType.TEXT)
    }
  }

  @After fun stopMockingLocation() = runBlocking { stopMockingDeviceLocation() }

  @Test
  fun offlineTheExplorerStillSeesWhatLoadedButCanDoNothingThatNeedsTheServer() = run {
    step("Register a new explorer and find the quest nearby, online") {
      composeTestRule.createAccount()
      composeTestRule.findTheQuestNearby(questTitle)
    }
    step("Offline, the banner says so and the map keeps the quest") {
      connection.goOffline()
      composeTestRule.waitFor(hasTestTag(C.Tag.OFFLINE_BANNER))
      // The nearby list stays open, its card merged with its lines
      composeTestRule.onNode(hasTestTag(C.Tag.NEARBY_CARD) and hasText(questTitle)).assertExists()
    }
    step("The quest's details open from the cache, but it can't be accepted") {
      composeTestRule.openTheShownQuest(venueName, questTitle)
      // A screen opened offline shows the phone offline only after OFFLINE_HINT_DELAY_MS
      composeTestRule.waitFor(hasTestTag(C.Tag.ACCEPT_QUEST_BUTTON) and isNotEnabled())
      composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()
    }
    step("The profile can't be saved") {
      composeTestRule.onNodeWithTag(C.Tag.PROFILE_TAB).performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.PROFILE_EDIT_ACTION))
      composeTestRule.onNodeWithTag(C.Tag.PROFILE_EDIT_ACTION).performClick()
      composeTestRule.waitFor(offlineHint(R.string.offline_profile_needs_connection))
      composeTestRule.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).assertIsNotEnabled()
      composeTestRule.onNodeWithTag(C.Tag.PROFILE_FORM_BACK).performClick()
    }
    step("Joining a party with a code says the phone is offline") {
      composeTestRule.onNodeWithTag(C.Tag.QUESTS_TAB).performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.OVERVIEW_JOIN_PARTY))
      composeTestRule.onNodeWithTag(C.Tag.OVERVIEW_JOIN_PARTY).performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.JOIN_PARTY_CODE))
      // Any well-formed code: it is looked up once it is complete
      val code = PARTY_CODE_ALPHABET.take(PARTY_CODE_LENGTH)
      composeTestRule.onNodeWithTag(C.Tag.JOIN_PARTY_CODE).performTextInput(code)
      composeTestRule.waitFor(
          hasTestTag(C.Tag.JOIN_PARTY_ERROR) and
              hasAnyDescendant(hasText(context.getString(R.string.join_party_offline)))
      )
    }
  }

  @Test
  fun aQuestAcceptedAsTheConnectionDropsWaitsToSendThenReachesTheVenue() = run {
    step("Register a new explorer and open the quest's details, online") {
      composeTestRule.createAccount()
      composeTestRule.findTheQuestNearby(questTitle)
      composeTestRule.openTheShownQuest(venueName, questTitle)
    }
    step("The connection drops as the explorer accepts: the bar says it waits to send") {
      connection.dropTheServer()
      composeTestRule.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.ACCEPT_QUEST_SENDING))
      composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()
    }
    // Firestore gives the reservation its id on the phone, before the server has it
    val reservationId = runBlocking { explorersReservationId() }
    step("The Quests tab lists it as waiting to send, and it can't be cancelled") {
      composeTestRule.seeTheQuestsCard(reservationId, questTitle, R.string.waiting_to_send)
      val cancel = hasTestTag(C.Tag.CANCEL_RESERVATION) and inTheCardOf(reservationId)
      // The card offers no cancel at all until the server has the reservation
      composeTestRule.onAllNodes(cancel, useUnmergedTree = true).assertCountEquals(0)
    }
    step("Back online, it reaches the server and waits for the venue") {
      connection.goOnline()
      composeTestRule.seeTheQuestsCard(reservationId, questTitle, R.string.overview_status_waiting)
      val onServer = runBlocking {
        withTimeout(SETUP_TIMEOUT_MS) {
          Firebase.firestore.waitForPendingWrites().await()
          ReservationRepositoryFirestore(Firebase.firestore)
              .observeForExplorer(Firebase.auth.currentUser!!.uid)
              .first { it.isNotEmpty() }
              .single()
        }
      }
      assertEquals(reservationId, onServer.id)
      assertEquals(ReservationStatus.PENDING, onServer.status)
    }
  }

  @Test
  fun offlineAnApprovedQuestStaysListedAndItsWrittenProofIsSentOnceOnline() = run {
    lateinit var reservationId: String
    step("Seed the explorer's reservation, which the venue approved") {
      reservationId = runBlocking {
        withTimeout(2 * SETUP_TIMEOUT_MS) {
          seedReservation(
              seedApp(),
              quest,
              venueEmail,
              explorerEmail,
              "Offline explorer",
              approved = true,
          )
        }
      }
    }
    step("The explorer signs in and the Quests tab lists the quest, online") {
      composeTestRule.signIn(explorerEmail, landsOn = C.Tag.NAV_BAR)
      composeTestRule.seeTheQuestsCard(reservationId, questTitle, R.string.overview_status_approved)
    }
    step("Offline, the Quests tab keeps it, and cancelling it needs a connection") {
      connection.goOffline()
      composeTestRule.waitFor(hasTestTag(C.Tag.OFFLINE_BANNER))
      composeTestRule.seeTheQuestsCard(reservationId, questTitle, R.string.overview_status_approved)
      val cancel = hasTestTag(C.Tag.CANCEL_RESERVATION) and inTheCardOf(reservationId)
      // Its screen shows the phone offline only after OFFLINE_HINT_DELAY_MS
      composeTestRule.waitFor(cancel and isNotEnabled())
    }
    step("The explorer sends a written answer from the quest's details, still offline") {
      composeTestRule.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_$reservationId").performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.QUEST_DETAIL_SCREEN))
      composeTestRule.sendAWrittenProof(ANSWER, offline = true)
    }
    step("Back online, the server has the proof, waiting for the venue") {
      connection.goOnline()
      val proof = serverProofOf(reservationId)
      assertEquals(Proof.Text(ANSWER), proof.proof)
      assertEquals(CompletionStatus.PENDING, proof.status)
    }
  }

  /** The id of the signed-in explorer's only reservation, read from the phone's cache. */
  private suspend fun explorersReservationId(): String =
      withTimeout(SETUP_TIMEOUT_MS) {
        ReservationRepositoryFirestore(Firebase.firestore)
            .observeForExplorer(Firebase.auth.currentUser!!.uid)
            .first { it.isNotEmpty() }
            .single()
            .id
      }

  /** A node inside the Quests tab's card of the reservation [reservationId]. */
  private fun inTheCardOf(reservationId: String) =
      hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_$reservationId"))

  /** The offline hint that says [message]. */
  private fun offlineHint(@StringRes message: Int): SemanticsMatcher =
      hasTestTag(C.Tag.OFFLINE_HINT) and hasAnyDescendant(hasText(context.getString(message)))
}
