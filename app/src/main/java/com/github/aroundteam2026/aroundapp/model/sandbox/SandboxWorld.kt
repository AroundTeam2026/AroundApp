// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.partyMemberId
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * What a [SandboxWorld] holds at one moment. It never changes; a write makes a new one.
 *
 * @property users Every profile, with unique uids.
 * @property venues Every venue, with unique ids.
 * @property quests Every quest, drafts and archived ones included, with unique ids.
 * @property reservations Every booking, whatever its status, with unique ids.
 * @property members Every membership in the parties of [reservations], withdrawn ones included, at
 *   most one per explorer and reservation.
 * @property completions The party's latest proof of each booking that has one, at most one per
 *   booking.
 */
data class SandboxSnapshot(
    val users: List<User> = emptyList(),
    val venues: List<Venue> = emptyList(),
    val quests: List<Quest> = emptyList(),
    val reservations: List<Reservation> = emptyList(),
    val members: List<PartyMember> = emptyList(),
    val completions: List<Completion> = emptyList(),
)

/**
 * The backend of a tutorial, in memory only: the single source of truth its `Sandbox*Repository`
 * classes read and write, so a change made through one reaches the screens that read another. It is
 * gone once nothing refers to it, and nothing in it reaches the real backend (docs/tutorials.md).
 *
 * @param now Clock for the times the world sets, in epoch milliseconds.
 * @param initial What the world starts with, stored exactly as given.
 * @throws IllegalArgumentException If two things of the same kind in [initial] share an id, two
 *   bookings share a party code, or something has an id the world could give to something new
 *   ([newId]).
 */
class SandboxWorld(
    internal val now: () -> Long = System::currentTimeMillis,
    initial: SandboxSnapshot = SandboxSnapshot(),
) {
  private val current = MutableStateFlow(initial)

  /** What the world holds now, and after every change. */
  val state: StateFlow<SandboxSnapshot> = current.asStateFlow()

  /** The photos sent as proofs, which [state]'s completions name by their location. */
  internal val proofPhotos = SandboxPhotos("proofs")

  private val lastId = AtomicInteger()

  init {
    requireIds("users", initial.users.map { it.uid })
    requireIds("venues", initial.venues.map { it.id })
    requireIds("quests", initial.quests.map { it.id })
    requireIds("reservations", initial.reservations.map { it.id })
    requireIds("members", initial.members.map { partyMemberId(it.reservationId, it.uid) })
    requireIds("completions", initial.completions.map { it.id })
    requireIds("party codes", initial.reservations.mapNotNull { it.partyCode })
  }

  /**
   * An id for something new, e.g. `sandbox-1`: counted rather than random, so a tutorial plays the
   * same way each time. The initial snapshot can't hold such ids, so a new one is never taken.
   */
  internal fun newId(): String = "$NEW_ID_START${lastId.incrementAndGet()}"

  /** Emits what [select] picks from the world, and again only when that changes. */
  internal fun <T> observe(select: (SandboxSnapshot) -> T): Flow<T> =
      state.map(select).distinctUntilChanged()

  /**
   * Applies [change] in one step, so no other write lands in between. It may run more than once, so
   * it mustn't do anything else. It refuses the write by throwing, e.g. with [check] or [require]:
   * nothing is stored, and the exception is the failure returned.
   */
  internal fun write(change: (SandboxSnapshot) -> SandboxSnapshot): Result<Unit> = runCatching {
    current.update(change)
  }

  private fun requireIds(what: String, ids: List<String>) {
    require(ids.distinct().size == ids.size) { "The sandbox's $what must have unique ids" }
    require(ids.none { it.startsWith(NEW_ID_START) }) {
      "The initial $what can't have ids starting with $NEW_ID_START, kept for new ones"
    }
  }

  private companion object {
    /** How the ids the world gives start, and no initial one may. */
    const val NEW_ID_START = "sandbox-"
  }
}

/** This list with [change] applied to the items [matches] picks. */
internal fun <T> List<T>.replace(matches: (T) -> Boolean, change: (T) -> T): List<T> = map {
  if (matches(it)) change(it) else it
}
