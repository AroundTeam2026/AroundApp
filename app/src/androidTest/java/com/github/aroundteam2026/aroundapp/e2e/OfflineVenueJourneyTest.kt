// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.kaspersky.kaspresso.testcases.api.testcase.TestCase
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The venue's main flows offline, through the app as it ships on the Auth and Firestore emulators,
 * against what the README's "Offline mode" promises (#884): the dashboard loads online, then the
 * phone goes offline with [DeviceConnection]. The explorer's side is in
 * [OfflineExplorerJourneyTest].
 */
@RunWith(AndroidJUnit4::class)
class OfflineVenueJourneyTest : TestCase() {
  private val connection = DeviceConnection()
  @get:Rule val e2e = E2eRule(connection)
  private val composeTestRule = e2e.composeTestRule
  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  private val id = UUID.randomUUID()
  private val venueEmail = "venue-$id@around.test"
  private val venueName = "Offline venue $id"
  private val questTitle = "Offline quest $id"
  private val newQuestTitle = "Quest written offline $id"

  private lateinit var quest: SeededQuest
  private lateinit var reservationId: String

  /**
   * Seeds a venue with an active quest, and an explorer's request for it, waiting for an answer.
   */
  @Before
  fun seedRequest(): Unit = runBlocking {
    // Two accounts and what they write: about twice what a single account needs
    withTimeout(2 * SETUP_TIMEOUT_MS) {
      val app = seedApp()
      quest = seedVenueAndQuest(app, venueEmail, venueName, questTitle, HERE, ProofType.TEXT)
      val explorerEmail = "explorer-$id@around.test"
      reservationId =
          seedReservation(
              app,
              quest,
              venueEmail,
              explorerEmail,
              "Offline explorer",
              approved = false,
          )
    }
  }

  @Test
  fun offlineTheVenueCannotAnswerARequestButItsNewQuestIsSentOnceOnline() = run {
    // Only this reservation's row, whatever else the dashboard lists
    val inItsRow = hasAnyAncestor(hasTestTag("${C.Tag.DASHBOARD_ROW}_$reservationId"))
    val approve = hasTestTag(C.Tag.DASHBOARD_ROW_APPROVE) and inItsRow
    val decline = hasTestTag(C.Tag.DASHBOARD_ROW_DECLINE) and inItsRow
    step("The venue signs in and its dashboard lists the request, which it can answer online") {
      composeTestRule.signIn(venueEmail, landsOn = C.Tag.VENUE_DASHBOARD_SCREEN)
      composeTestRule.waitFor(approve)
      composeTestRule.onNode(approve, useUnmergedTree = true).assertIsEnabled()
    }
    step("Offline, the dashboard says answering needs a connection, and can't answer") {
      connection.goOffline()
      val needsConnection = context.getString(R.string.offline_answer_needs_connection)
      composeTestRule.waitFor(
          hasTestTag(C.Tag.OFFLINE_HINT) and hasAnyDescendant(hasText(needsConnection))
      )
      composeTestRule.onNode(approve, useUnmergedTree = true).assertIsNotEnabled()
      composeTestRule.onNode(decline, useUnmergedTree = true).assertIsNotEnabled()
    }
    step("A quest created offline is listed as waiting to send") {
      composeTestRule.onNodeWithTag(C.Tag.VENUE_QUESTS_TAB).performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.VENUE_QUEST_TITLE) and hasText(questTitle))
      composeTestRule.onNodeWithTag(C.Tag.VENUE_NEW_QUEST).performClick()
      composeTestRule.createTheQuest(newQuestTitle)
      composeTestRule.waitFor(hasTestTag(C.Tag.VENUE_QUEST_TITLE) and hasText(newQuestTitle))
      // The seeded quest is on the server, so the new one is the only one waiting
      composeTestRule.waitFor(hasTestTag(C.Tag.VENUE_QUEST_SENDING))
    }
    step("Back online, the server has it, and nothing waits to send any more") {
      connection.goOnline()
      composeTestRule.waitUntilGone(C.Tag.VENUE_QUEST_SENDING)
      val onServer = runBlocking {
        withTimeout(SETUP_TIMEOUT_MS) {
          Firebase.firestore.waitForPendingWrites().await()
          QuestRepositoryFirestore(Firebase.firestore)
              .observeQuestsByVenue(quest.venueId)
              .first { quests -> quests.any { it.title == newQuestTitle } }
              .single { it.title == newQuestTitle }
        }
      }
      assertEquals(QuestStatus.ACTIVE, onServer.status)
    }
  }
}
