// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.approveBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.sandbox.joinParty
import kotlin.time.Duration
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plays the other side of a tutorial: the venue for an explorer, the party for a venue. It watches
 * the world and acts on it through the world's server-side actions, as the real venue or party
 * would through the backend, never through the user's repositories (docs/tutorials.md, decision 5).
 */
fun interface TutorialActor {
  /** Plays on [world] until cancelled, with delays on the caller's clock. */
  suspend fun play(world: SandboxWorld)
}

/** The actors a flow writes inside `actors { }`. Those for proofs come with the flows, in #1095. */
@TutorialDsl
class ActorsBuilder internal constructor() {
  internal val actors = mutableListOf<TutorialActor>()

  /**
   * The venue approves each pending booking [after] it appears. If it can't yet, e.g. the party is
   * too small, it tries again [after] the world next changes.
   */
  fun venueApprovesBookings(after: Duration) {
    actors +=
        eachOnce(
            after,
            pick = { world ->
              world.reservations.filter { it.status == ReservationStatus.PENDING }.map { it.id }
            },
            act = { id -> approveBooking(id) },
        )
  }

  /**
   * A party books each active quest that has no booking yet, [after] it is published. [members] are
   * the party's uids, its creator first; as many join as the quest's minimum party size asks. The
   * booking carries the creator's name from the world's users, so the scenario should hold them.
   *
   * @throws IllegalArgumentException If [members] is empty.
   */
  fun partyBooks(after: Duration, members: List<String>) {
    require(members.isNotEmpty()) { "A party needs at least its creator" }
    actors +=
        eachOnce(
            after,
            pick = { world ->
              world.quests
                  .filter { quest ->
                    quest.status == QuestStatus.ACTIVE &&
                        world.reservations.none { it.questId == quest.id }
                  }
                  .map { it.id }
            },
            act = { questId -> bookWithParty(questId, members) },
        )
  }
}

/**
 * Runs [act] on each id [pick] finds in the world, [after] it first appears, once. If [act] fails,
 * the id is tried again the next time the world changes. Every actor of ActorsBuilder uses it.
 */
internal fun eachOnce(
    after: Duration,
    pick: (SandboxSnapshot) -> List<String>,
    act: SandboxWorld.(String) -> Result<*>,
) = TutorialActor { world ->
  coroutineScope {
    // ponytail: one coroutine per id, fine for the handful a tutorial holds
    val started = mutableSetOf<String>()
    world.state.collect { snapshot ->
      for (id in pick(snapshot) - started) {
        started += id
        launch {
          delay(after)
          if (world.act(id).isFailure) started -= id
        }
      }
    }
  }
}

/** Books the quest [questId] for [members]' party, filled to the quest's minimum party size. */
private fun SandboxWorld.bookWithParty(questId: String, members: List<String>): Result<String> {
  val world = state.value
  val quest =
      world.quests.find { it.id == questId }
          ?: return Result.failure(NoSuchElementException("No quest $questId"))
  val creator = members.first()
  val name = world.users.find { it.uid == creator }?.displayName.orEmpty()
  val booking =
      newPendingReservation(quest.id, quest.venueId, explorerName = name, slotStart = now())
  return book(booking, creator).onSuccess { id ->
    members.drop(1).take(quest.minPartySize - 1).forEach { joinParty(id, it) }
  }
}
