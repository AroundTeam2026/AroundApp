// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Reads and writes [PartyMember]s. ViewModels depend on this interface only. */
interface PartyRepository {
  /**
   * Makes [uid] a [PartyMemberStatus.JOINED] member of [reservationId]'s party, joined now.
   *
   * The rules allow it only as oneself, once, for a pending reservation whose party is below its
   * quest's [partyCapacity].
   *
   * @return Whether the server confirmed the join, or a failure if [uid] already has a membership
   *   (whatever its status), if the party is full, or if the write failed.
   */
  suspend fun join(reservationId: String, uid: String): Result<WriteConfirmation>

  /**
   * Marks [uid]'s membership in [reservationId]'s party [PartyMemberStatus.WITHDRAWN]; it is kept.
   *
   * The rules allow it only for oneself, while the reservation is pending or approved and before
   * the party sent its proof; the creator cancels instead. An approved party may so drop below its
   * quest's size ([meetsPartySize]); the reservation stays approved.
   *
   * @return Success, or a failure if there is no such membership, it is already withdrawn
   *   ([IllegalStateException]), or the write is refused or fails.
   */
  suspend fun withdraw(reservationId: String, uid: String): Result<Unit>

  /**
   * Observes the party of [reservationId], emitting again whenever a member joins or withdraws.
   *
   * @param reservationId Id of the reservation.
   * @return Every membership, joined or withdrawn, in unspecified order.
   * @throws Exception From the flow if the backend stops the listener, e.g. for someone outside the
   *   party. Collectors must catch it (e.g. with `.catch`) or it crashes their scope.
   */
  fun observeMembers(reservationId: String): Flow<List<PartyMember>>

  /**
   * Observes [uid]'s own membership in the party of [reservationId], as this device sees it, with
   * its [PartyMember.pendingWrite]. Emits on collection, then whenever it changes, including when
   * the server confirms a write.
   *
   * A join made offline shows at once with a pending write. When the server gets it, the pending
   * write goes away if it accepts the join; if it refuses, the membership goes back to what the
   * server has: none, which emits null, or a withdrawn one.
   *
   * @return the membership, or null while [uid] has none.
   * @throws Exception from the flow if the backend stops the listener, e.g. after sign-out.
   */
  fun observeMembership(reservationId: String, uid: String): Flow<PartyMember?>
}

/**
 * Observes the parties of [reservationIds], emitting once all are read and then on each change.
 *
 * @return Every membership, joined or withdrawn, keyed by reservation id with every id present; an
 *   empty map at once for no ids.
 * @throws Exception From the flow if any party's listener fails, as in [observeMembers].
 */
fun PartyRepository.observeParties(
    reservationIds: Collection<String>
): Flow<Map<String, List<PartyMember>>> {
  val ids = reservationIds.distinct()
  if (ids.isEmpty()) return flowOf(emptyMap())
  return combine(ids.map { id -> observeMembers(id).map { id to it } }) { it.toMap() }
}

/**
 * Observes the [PartyMemberStatus.JOINED] members of the parties of the reservations
 * [reservationIds] gives, as [observeParties] does for each set of ids. The parties are read again
 * only when the ids change, and a set that replaces another drops its parties. Right after that, a
 * collector that needs the parties of the new ids must wait for a map with all of them: the
 * previous one is still the latest until then.
 *
 * @return The joined members keyed by reservation id, with every id present.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun PartyRepository.observeJoinedMembers(
    reservationIds: Flow<Collection<String>>
): Flow<Map<String, List<PartyMember>>> =
    reservationIds
        .distinctUntilChanged()
        .flatMapLatest { observeParties(it) }
        .map { parties -> parties.mapValues { (_, members) -> members.filter { it.isJoined } } }

/**
 * Observes how many explorers are [PartyMemberStatus.JOINED] in each of [reservationIds]' parties;
 * emits and fails as [observeParties] does.
 *
 * @return The joined count keyed by reservation id, with every id present; empty for no ids.
 */
fun PartyRepository.observeJoinedCounts(
    reservationIds: Collection<String>
): Flow<Map<String, Int>> =
    observeParties(reservationIds).map { parties ->
      parties.mapValues { (_, members) -> members.count { it.isJoined } }
    }
