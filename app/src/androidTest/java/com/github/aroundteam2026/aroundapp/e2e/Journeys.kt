// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryFirestore
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Waits for a node matching [matcher], including one inside a clickable row's merged node. */
fun ComposeTestRule.waitFor(matcher: SemanticsMatcher) =
    waitUntil(TIMEOUT_MS) {
      onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

/** Waits until no node is tagged [tag], e.g. once a screen closed. */
fun ComposeTestRule.waitUntilGone(tag: String) =
    waitUntil(TIMEOUT_MS) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty() }

/** The card of the quest [questTitle] in the map's nearby quests, merged with its lines. */
private fun nearbyCard(questTitle: String) = hasTestTag(C.Tag.NEARBY_CARD) and hasText(questTitle)

/** Opens the map's nearby quests and scrolls their list until the quest [questTitle] shows. */
fun ComposeTestRule.findTheQuestNearby(questTitle: String) {
  onNodeWithTag(C.Tag.MAP_TAB).performClick()
  onNodeWithTag(C.Tag.NEARBY_BUTTON).performClick()
  waitFor(hasTestTag(C.Tag.NEARBY_LIST))
  // Other tests' quests can come first, and the quest can take a moment to arrive
  waitUntil(TIMEOUT_MS) {
    runCatching { onNodeWithTag(C.Tag.NEARBY_LIST).performScrollToNode(nearbyCard(questTitle)) }
        .isSuccess
  }
  onNode(nearbyCard(questTitle)).assertIsDisplayed()
}

/**
 * Taps the quest [questTitle], shown in the nearby quests, and waits for its details, at
 * [venueName], to show it.
 */
fun ComposeTestRule.openTheShownQuest(venueName: String, questTitle: String) {
  onNode(nearbyCard(questTitle)).performClick()
  waitFor(hasTestTag(C.Tag.QUEST_DETAIL_TITLE) and hasText(questTitle))
  waitFor(hasTestTag(C.Tag.QUEST_DETAIL_VENUE_NAME) and hasText(venueName))
}

/**
 * Opens the explorer's Quests tab and waits for the card of the reservation [reservationId] to show
 * [questTitle] and the status [status], a string resource such as
 * `R.string.overview_status_waiting`. A completed quest isn't there, but in the history (#944).
 */
fun ComposeTestRule.seeTheQuestsCard(
    reservationId: String,
    questTitle: String,
    @StringRes status: Int,
) {
  onNodeWithTag(C.Tag.QUESTS_TAB).performClick()
  seeTheCard(reservationId, questTitle, status, completed = false)
}

/**
 * Opens the explorer's quest history from their Profile and waits for the card of the reservation
 * [reservationId] to show [questTitle] as completed.
 */
fun ComposeTestRule.seeTheCompletedQuest(reservationId: String, questTitle: String) {
  onNodeWithTag(C.Tag.PROFILE_TAB).performClick()
  waitFor(hasTestTag(C.Tag.PROFILE_HISTORY))
  onNodeWithTag(C.Tag.PROFILE_HISTORY).performScrollTo().performClick()
  waitFor(hasTestTag(C.Tag.HISTORY_SCREEN))
  seeTheCard(reservationId, questTitle, R.string.overview_status_completed, completed = true)
}

/**
 * Waits for the card of the reservation [reservationId] to show [questTitle] and the status
 * [status]. A [completed] card adds its day after its status (#739).
 */
private fun ComposeTestRule.seeTheCard(
    reservationId: String,
    questTitle: String,
    @StringRes status: Int,
    completed: Boolean,
) {
  // Only this reservation's card, whatever else the screen lists
  val inItsCard = hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_$reservationId"))
  waitFor(hasTestTag(C.Tag.OVERVIEW_ROW_TITLE) and hasText(questTitle) and inItsCard)
  val text = InstrumentationRegistry.getInstrumentation().targetContext.getString(status)
  // The card shows its status in capitals
  val itsStatus =
      hasText(text, substring = completed, ignoreCase = true) and
          hasAnyAncestor(hasTestTag(C.Tag.OVERVIEW_ROW_STATUS)) and
          inItsCard
  waitFor(itsStatus)
  onNode(itsStatus, useUnmergedTree = true).assertIsDisplayed()
}

/**
 * From the details of a quest whose reservation the venue approved, sends [answer] as its written
 * proof with the device at [HERE], inside the quest's radius, and waits for the form to close.
 *
 * @param offline Whether the phone is offline: the form then stays open, saying the proof waits to
 *   send, which this waits for instead.
 */
fun ComposeTestRule.sendAWrittenProof(answer: String, offline: Boolean = false) {
  // Offered once the details know the reservation is approved and has no proof yet
  waitFor(hasTestTag(C.Tag.SUBMIT_PROOF_BUTTON))
  onNodeWithTag(C.Tag.SUBMIT_PROOF_BUTTON).performClick()
  // The answer's field shows once the form has loaded the reservation and its quest
  waitFor(hasTestTag(C.Tag.COMPLETION_ANSWER))
  onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput(answer)
  closeKeyboard()
  // Sending checks that a fresh fix of the device is inside the quest's radius, then closes the
  // form once the server has the proof
  whileReportingLocation(HERE) {
    onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsEnabled().performClick()
    if (offline) {
      val note =
          InstrumentationRegistry.getInstrumentation()
              .targetContext
              .getString(R.string.waiting_to_send_note)
      waitFor(hasTestTag(C.Tag.COMPLETION_HINT) and hasText(note))
    } else {
      waitUntilGone(C.Tag.COMPLETION_SCREEN)
    }
  }
}

/**
 * The proof of the reservation [reservationId] as the server has it, once the app's writes reached
 * it. The app writes without waiting for the server; a write the rules refuse is rolled back, so it
 * never shows up and this times out.
 */
fun serverProofOf(reservationId: String): Completion = runBlocking {
  withTimeout(SETUP_TIMEOUT_MS) {
    Firebase.firestore.waitForPendingWrites().await()
    CompletionRepositoryFirestore(Firebase.firestore)
        .observeForReservation(reservationId)
        .first { it.isNotEmpty() }
        .single()
  }
}

/**
 * Fills the open "New quest" form with [title] and a description and requirements, saves it, and
 * waits for the form to close.
 */
fun ComposeTestRule.createTheQuest(title: String) {
  waitFor(hasTestTag(C.Tag.CREATE_QUEST_SCREEN))
  listOf(
          C.Tag.CREATE_QUEST_TITLE to title,
          C.Tag.CREATE_QUEST_DESCRIPTION to "Find the hidden fox",
          C.Tag.CREATE_QUEST_REQUIREMENTS to "A photo of the fox",
      )
      .forEach { (tag, text) -> onNodeWithTag(tag).performScrollTo().performTextInput(text) }
  // Enabled once the form has read the venue's location, where the quest goes
  waitFor(hasTestTag(C.Tag.CREATE_QUEST_SUBMIT) and isEnabled())
  // The button is in the screen's bottom bar, outside the form's scrolling column
  closeKeyboard()
  onNodeWithTag(C.Tag.CREATE_QUEST_SUBMIT).performClick()
  // Saving closes the form, back to the Quests tab it was opened from
  waitUntilGone(C.Tag.CREATE_QUEST_SCREEN)
}
