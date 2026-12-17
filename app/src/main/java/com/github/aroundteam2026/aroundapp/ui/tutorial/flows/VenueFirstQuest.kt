// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial.flows

import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.APPROVE_BOOKING
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.APPROVE_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.CONFIRM_APPROVE_BOOKING
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.DASHBOARD_TAB
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEW_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.OPEN_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.PUBLISH_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.QUEST_DESCRIPTION
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.QUEST_REQUIREMENTS
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.QUEST_TITLE
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.TEXT_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.VENUE_QUESTS_TAB
import com.github.aroundteam2026.aroundapp.ui.tutorial.tap
import com.github.aroundteam2026.aroundapp.ui.tutorial.tutorial
import com.github.aroundteam2026.aroundapp.ui.tutorial.type
import kotlin.time.Duration.Companion.seconds

/** The practice party's leader in the venue's world. */
internal const val PRACTICE_LEADER_UID = "practice-sam"

/** What the practice party sends as its proof. */
// ponytail: in code, not tutorial_strings.xml, as actors get no strings; move it there if they do
internal const val PRACTICE_PARTY_ANSWER = "Done, and we loved it!"

/**
 * The venue's first quest (#793): write a quest in the real form, approve the booking a practice
 * party makes, and approve the proof it sends. The venue practises on Practice Café, never on a
 * copy of its own venue (PO answer 1), placed under the player's uid since a venue's id is its
 * owner's.
 */
val VenueFirstQuest =
    tutorial(id = "venue-first-quest", version = 2, role = Role.VENUE) {
      title(R.string.tutorial_venue_first_quest)
      scenario { origin, player, string ->
        val leader =
            User(PRACTICE_LEADER_UID, string(R.string.tutorial_party_leader), Role.EXPLORER, 0L)
        SandboxSnapshot(
            users = listOf(leader),
            venues = listOf(practiceCafe(player, origin, string)),
        )
      }
      actors {
        partyBooks(after = 1.5.seconds, members = listOf(PRACTICE_LEADER_UID))
        partySendsProof(
            after = 1.5.seconds,
            from = PRACTICE_LEADER_UID,
            answer = PRACTICE_PARTY_ANSWER,
        )
      }
      step(R.string.tutorial_venue_open_quests, VENUE_QUESTS_TAB, perform = tap(VENUE_QUESTS_TAB)) {
        NEW_QUEST in visible || QUEST_TITLE in visible || world.quests.isNotEmpty()
      }
      step(R.string.tutorial_venue_new_quest, NEW_QUEST, perform = tap(NEW_QUEST)) {
        QUEST_TITLE in visible || world.quests.isNotEmpty()
      }
      step(
          R.string.tutorial_venue_write_quest,
          QUEST_TITLE,
          perform =
              listOf(
                  type(QUEST_TITLE, "Name the café cat"),
                  type(QUEST_DESCRIPTION, "Come by and meet our cat."),
                  type(QUEST_REQUIREMENTS, "Tell us the cat's name."),
                  tap(TEXT_PROOF),
                  tap(PUBLISH_QUEST),
              ),
      ) {
        // The practice party can only answer a text quest
        world.quests.any { it.status == QuestStatus.ACTIVE && it.proofType == ProofType.TEXT }
      }
      step(R.string.tutorial_venue_wait_for_booking) { world.reservations.isNotEmpty() }
      step(R.string.tutorial_venue_open_dashboard, DASHBOARD_TAB, perform = tap(DASHBOARD_TAB)) {
        APPROVE_BOOKING in visible ||
            world.reservations.any { it.status == ReservationStatus.APPROVED }
      }
      step(R.string.tutorial_venue_approve, APPROVE_BOOKING, perform = tap(APPROVE_BOOKING)) {
        CONFIRM_APPROVE_BOOKING in visible ||
            world.reservations.any { it.status == ReservationStatus.APPROVED }
      }
      // Approve asks first (#1093). No highlight: the dialog is a window of its own, above the
      // overlay, so a spotlight would sit behind its scrim, measured in the dialog's window.
      step(R.string.tutorial_venue_confirm_approve, perform = tap(CONFIRM_APPROVE_BOOKING)) {
        world.reservations.any { it.status == ReservationStatus.APPROVED }
      }
      step(R.string.tutorial_venue_wait_for_proof) { world.completions.isNotEmpty() }
      step(R.string.tutorial_venue_open_proof, OPEN_PROOF, perform = tap(OPEN_PROOF)) {
        APPROVE_PROOF in visible || world.completions.any { it.status == CompletionStatus.APPROVED }
      }
      step(R.string.tutorial_venue_approve_proof, APPROVE_PROOF, perform = tap(APPROVE_PROOF)) {
        world.completions.any { it.status == CompletionStatus.APPROVED }
      }
    }
