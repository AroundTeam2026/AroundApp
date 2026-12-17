// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial.flows

import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialState
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.ACCEPT_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.MAP_TAB
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUESTS
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUEST_CARD
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.PROOF_ANSWER
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.SEND_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.SUBMIT_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.tap
import com.github.aroundteam2026.aroundapp.ui.tutorial.tutorial
import com.github.aroundteam2026.aroundapp.ui.tutorial.type
import kotlin.time.Duration.Companion.seconds

/** The practice venue's id in the explorer's world. */
internal const val PRACTICE_CAFE_ID = "practice-cafe"

/** The practice quest's id in the explorer's world. */
internal const val PRACTICE_QUEST_ID = "practice-quest"

/**
 * How far north of the user the practice café is: inside the quest's unlock radius
 * ([QuestLimits.DEFAULT_RADIUS_METERS]), so the proof can be sent from where the user stands.
 */
private const val CAFE_NORTH_METERS = 30.0

/** Metres in one degree of latitude, anywhere on Earth. */
private const val METERS_PER_DEGREE_OF_LATITUDE = 111_320.0

/**
 * The explorer's first quest (#793): open the map, list the quests nearby, open the practice quest,
 * accept it, send a text proof once the practice venue approves the booking, and get the reward
 * once it approves the proof.
 */
val ExplorerFirstQuest =
    tutorial(id = "explorer-first-quest", version = 1, role = Role.EXPLORER) {
      title(R.string.tutorial_explorer_first_quest)
      scenario { origin, player, string -> practiceQuestNearby(origin, player, string) }
      actors {
        venueApprovesBookings(after = 1.5.seconds)
        venueApprovesProofs(after = 1.5.seconds)
      }
      step(R.string.tutorial_explorer_open_map, MAP_TAB, perform = tap(MAP_TAB)) {
        NEARBY_QUESTS in visible || nearbyListed()
      }
      step(R.string.tutorial_explorer_list_nearby, NEARBY_QUESTS, perform = tap(NEARBY_QUESTS)) {
        nearbyListed()
      }
      step(
          R.string.tutorial_explorer_open_quest,
          NEARBY_QUEST_CARD,
          perform = tap(NEARBY_QUEST_CARD),
      ) {
        // The nearby card has its own "Accept quest", which skips the quest page
        ACCEPT_QUEST in visible || world.reservations.isNotEmpty()
      }
      step(R.string.tutorial_explorer_accept, ACCEPT_QUEST, perform = tap(ACCEPT_QUEST)) {
        world.reservations.isNotEmpty()
      }
      step(R.string.tutorial_explorer_wait_for_venue) {
        world.reservations.any { it.status == ReservationStatus.APPROVED }
      }
      step(
          R.string.tutorial_explorer_send_proof,
          SUBMIT_PROOF,
          perform =
              listOf(tap(SUBMIT_PROOF), type(PROOF_ANSWER, "A pumpkin latte"), tap(SEND_PROOF)),
      ) {
        world.completions.isNotEmpty()
      }
      step(R.string.tutorial_explorer_reward) {
        world.completions.any { it.status == CompletionStatus.APPROVED }
      }
    }

/** Whether the user got to the nearby quests' list, or past it. */
private fun TutorialState.nearbyListed() =
    NEARBY_QUEST_CARD in visible || ACCEPT_QUEST in visible || world.reservations.isNotEmpty()

/** Practice Café, with the id [id], at [location]. */
internal fun practiceCafe(id: String, location: Location, string: (Int) -> String) =
    Venue(
        id = id,
        name = string(R.string.tutorial_cafe_name),
        location = location,
        radiusMeters = QuestLimits.DEFAULT_RADIUS_METERS,
        address = null,
        createdAt = 0L,
    )

/**
 * [player], who can only book with a profile, and Practice Café just north of [origin], with one
 * active quest for a party of one.
 */
private fun practiceQuestNearby(
    origin: Location,
    player: String,
    string: (Int) -> String,
): SandboxSnapshot {
  val north = origin.copy(lat = origin.lat + CAFE_NORTH_METERS / METERS_PER_DEGREE_OF_LATITUDE)
  val cafe = practiceCafe(PRACTICE_CAFE_ID, north, string)
  val quest =
      Quest(
          id = PRACTICE_QUEST_ID,
          venueId = cafe.id,
          radiusMeters = QuestLimits.DEFAULT_RADIUS_METERS,
          title = string(R.string.tutorial_quest_title),
          description = string(R.string.tutorial_quest_description),
          requirements = string(R.string.tutorial_quest_requirements),
          proofType = ProofType.TEXT,
          reward = Reward.FreeItem(name = string(R.string.tutorial_reward), specifics = null),
          status = QuestStatus.ACTIVE,
          createdAt = 0L,
          updatedAt = 0L,
      )
  val you = User(player, string(R.string.tutorial_player), Role.EXPLORER, createdAt = 0L)
  return SandboxSnapshot(users = listOf(you), venues = listOf(cafe), quests = listOf(quest))
}
