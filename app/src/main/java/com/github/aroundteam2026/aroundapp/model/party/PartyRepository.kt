// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Reads and writes [PartyMember]s. ViewModels depend on this interface only. */
interface PartyRepository {
  /**
   * Makes [uid] a [PartyMemberStatus.JOINED] member of the party of [reservationId]. The repository
   * sets `joinedAt` and `updatedAt`.
   *
   * The security rules only let an explorer join as themselves, a pending reservation, once, while
   * it has fewer joined members than the [partyCapacity] of its quest: the Firestore implementation
   * fails when the server refuses.
   *
   * @return whether the server confirmed the join, or a failure if [uid] already has a membership
   *   for this reservation, whatever its status, if the party is full, or if the write failed.
   */
  suspend fun join(reservationId: String, uid: String): Result<WriteConfirmation>

  /**
   * Moves [uid]'s membership in the party of [reservationId] to [PartyMemberStatus.WITHDRAWN] and
   * sets its `updatedAt`. The membership is kept.
   *
   * The security rules only let an explorer withdraw themselves, while the reservation is pending
   * or approved and before their party sent its proof. The creator can't withdraw and cancels the
   * reservation instead. Withdrawing can take an approved party below the size its quest asks for
   * ([meetsPartySize]); the reservation stays approved.
   *
   * @return success, or a failure if there is no such membership, if it is already withdrawn
   *   ([IllegalStateException]), if the rules refuse the withdrawal, or if the write failed.
   */
  suspend fun withdraw(reservationId: String, uid: String): Result<Unit>

  /**
   * Observes the party of one reservation. Emits the current members on collection, then again
   * whenever one joins or withdraws.
   *
   * @param reservationId id of the reservation.
   * @return every membership of that reservation, joined or withdrawn, in unspecified order.
   * @throws Exception from the flow if the backend stops the listener (e.g. permission denied for
   *   someone outside the party). Collectors must catch it, e.g. with `.catch`, or it crashes their
   *   scope.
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
 * Observes the party of each reservation of [reservationIds], joined and withdrawn members alike.
 * Emits once every party has been read, then again whenever one changes.
 *
 * @return every membership of each party, keyed by reservation id, with every id of
 *   [reservationIds]; an empty map at once when there are none.
 * @throws Exception from the flow if the listener of any party fails, as [observeMembers] does.
 */
fun PartyRepository.observeParties(
    reservationIds: Collection<String>
): Flow<Map<String, List<PartyMember>>> {
  val ids = reservationIds.distinct()
  if (ids.isEmpty()) return flowOf(emptyMap())
  return combine(ids.map { id -> observeMembers(id).map { id to it } }) { it.toMap() }
}

/**
 * Observes how many explorers are [PartyMemberStatus.JOINED] in the party of each reservation of
 * [reservationIds]; emits and fails as [observeParties] does.
 *
 * @return the number of joined members, keyed by reservation id, with every id of [reservationIds];
 *   an empty map at once when there are none.
 */
fun PartyRepository.observeJoinedCounts(
    reservationIds: Collection<String>
): Flow<Map<String, Int>> =
    observeParties(reservationIds).map { parties ->
      parties.mapValues { (_, members) -> members.count { it.isJoined } }
    }
