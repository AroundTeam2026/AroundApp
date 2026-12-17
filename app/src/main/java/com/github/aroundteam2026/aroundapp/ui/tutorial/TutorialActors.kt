// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.isActive
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.approveBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.approveProof
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.sandbox.joinParty
import com.github.aroundteam2026.aroundapp.model.sandbox.submitProof
import kotlin.time.Duration
import kotlinx.coroutines.Job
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

/** The actors a flow writes inside `actors { }`. */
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
   * A party books each active quest that has no active booking, [after] it is published or the
   * venue declined its last one. [members] are the party's uids, its creator first; as many join as
   * the quest's minimum party size asks, made-up friends filling in for those [members] lacks. The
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
                        world.reservations.none { it.questId == quest.id && it.status.isActive }
                  }
                  .map { it.id }
            },
            act = { questId -> bookWithParty(questId, members) },
        )
  }

  /** The venue approves each pending proof [after] it is sent. */
  fun venueApprovesProofs(after: Duration) {
    actors +=
        eachOnce(
            after,
            pick = { world ->
              world.completions.filter { it.status == CompletionStatus.PENDING }.map { it.id }
            },
            act = { id -> approveProof(id) },
        )
  }

  /**
   * The party of each approved booking of a text quest sends [answer] as its proof, [after] the
   * venue approves the booking or rejects the last proof. Its first member sends it.
   */
  // ponytail: text quests only, as a scripted party has no photo to send. The venue's flow asks for
  // a text quest; a photo would need a stock picture in the sandbox's photos.
  fun partySendsProof(after: Duration, answer: String) {
    actors +=
        eachOnce(
            after,
            pick = { world ->
              world.reservations
                  .filter { booking ->
                    booking.status == ReservationStatus.APPROVED &&
                        world.quests.any {
                          it.id == booking.questId && it.proofType == ProofType.TEXT
                        } &&
                        world.completions.none {
                          it.reservationId == booking.id && it.status != CompletionStatus.REJECTED
                        }
                  }
                  .map { it.id }
            },
            act = { id -> sendTextProof(id, answer) },
        )
  }
}

/** The first member of the party of [reservationId] sends [answer] as its proof. */
private fun SandboxWorld.sendTextProof(reservationId: String, answer: String): Result<Unit> {
  val world = state.value
  val booking = world.reservations.find { it.id == reservationId }
  val sender = world.members.find { it.reservationId == reservationId && it.isJoined }
  return if (booking == null || sender == null) {
    Result.failure(NoSuchElementException("No party for $reservationId"))
  } else {
    submitProof(reservationId, booking.venueId, sender.uid, Proof.Text(answer))
  }
}

/**
 * Runs [act] once on each id [pick] finds in the world, [after] it appears. An id that leaves
 * before then is dropped, and one that comes back, e.g. a quest whose booking the venue declined,
 * is acted on again. If [act] fails, the id is tried again the next time the world changes. Every
 * actor of ActorsBuilder uses it.
 */
internal fun eachOnce(
    after: Duration,
    pick: (SandboxSnapshot) -> List<String>,
    act: SandboxWorld.(String) -> Result<*>,
) = TutorialActor { world ->
  coroutineScope {
    // One coroutine per id picked, waiting or done: a tutorial holds a handful
    val acting = mutableMapOf<String, Job>()
    world.state.collect { snapshot ->
      val picked = pick(snapshot).toSet()
      for (id in acting.keys - picked) acting.getValue(id).cancel()
      acting.keys.retainAll(picked)
      for (id in picked - acting.keys) {
        acting[id] = launch {
          delay(after)
          if (world.act(id).isFailure) acting.remove(id)
        }
      }
    }
  }
}

/**
 * Books the quest [questId] for [members]' party, filled to the quest's minimum party size: a venue
 * can ask for up to MAX_PARTY_SIZE people, so made-up friends of the creator join if [members] has
 * too few.
 */
internal fun SandboxWorld.bookWithParty(questId: String, members: List<String>): Result<String> {
  val world = state.value
  val quest =
      world.quests.find { it.id == questId }
          ?: return Result.failure(NoSuchElementException("No quest $questId"))
  val creator = members.first()
  val name = world.users.find { it.uid == creator }?.displayName.orEmpty()
  val booking =
      newPendingReservation(quest.id, quest.venueId, explorerName = name, slotStart = now())
  val friends = (members.size until quest.minPartySize).map { "$creator-friend-$it" }
  return book(booking, creator).onSuccess { id ->
    (members.drop(1) + friends).take(quest.minPartySize - 1).forEach { joinParty(id, it) }
  }
}
