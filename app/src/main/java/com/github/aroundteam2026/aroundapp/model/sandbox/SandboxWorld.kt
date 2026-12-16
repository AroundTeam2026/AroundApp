// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.partyMemberId
import com.github.aroundteam2026.aroundapp.model.quest.Quest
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
 */
data class SandboxSnapshot(
    val users: List<User> = emptyList(),
    val venues: List<Venue> = emptyList(),
    val quests: List<Quest> = emptyList(),
    val reservations: List<Reservation> = emptyList(),
    val members: List<PartyMember> = emptyList(),
)

/**
 * The backend of a tutorial, in memory only: the single source of truth its `Sandbox*Repository`
 * classes read and write, so a change made through one reaches the screens that read another. It is
 * gone once nothing refers to it, and nothing in it reaches the real backend (docs/tutorials.md).
 *
 * @param now Clock for the times the world sets, in epoch milliseconds.
 * @param initial What the world starts with, stored exactly as given.
 * @throws IllegalArgumentException If two things of the same kind in [initial] share an id.
 */
class SandboxWorld(
    internal val now: () -> Long = System::currentTimeMillis,
    initial: SandboxSnapshot = SandboxSnapshot(),
) {
  private val current = MutableStateFlow(initial)

  /** What the world holds now, and after every change. */
  val state: StateFlow<SandboxSnapshot> = current.asStateFlow()

  private val lastId = AtomicInteger()

  init {
    requireUnique("users", initial.users.map { it.uid })
    requireUnique("venues", initial.venues.map { it.id })
    requireUnique("quests", initial.quests.map { it.id })
    requireUnique("reservations", initial.reservations.map { it.id })
    requireUnique("members", initial.members.map { partyMemberId(it.reservationId, it.uid) })
  }

  /**
   * An id for something new, e.g. `sandbox-1`: counted rather than random, so a tutorial plays the
   * same way each time. The ids of the initial snapshot shouldn't look like it.
   */
  internal fun newId(): String = "sandbox-${lastId.incrementAndGet()}"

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

  private fun requireUnique(what: String, ids: List<String>) =
      require(ids.distinct().size == ids.size) { "The sandbox's $what must have unique ids" }
}

/** This list with [change] applied to the items [matches] picks. */
internal fun <T> List<T>.replace(matches: (T) -> Boolean, change: (T) -> T): List<T> = map {
  if (matches(it)) change(it) else it
}
