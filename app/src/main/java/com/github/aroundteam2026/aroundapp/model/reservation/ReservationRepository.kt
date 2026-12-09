// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_CODE_ATTEMPTS
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_CODE_LOOKUPS
import com.github.aroundteam2026.aroundapp.model.party.PartyCodeNotFoundException
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.TooManyPartyCodeLookupsException
import com.github.aroundteam2026.aroundapp.model.party.meetsPartySize
import kotlinx.coroutines.flow.Flow

/** Reads and writes [Reservation]s. ViewModels depend on this interface only. */
interface ReservationRepository {
  /**
   * Stores a new pending reservation with a unique party code, and makes [creatorUid] the first
   * [PartyMemberStatus.JOINED] member of its party, in one atomic write. Tries at most
   * [MAX_PARTY_CODE_ATTEMPTS] codes, then fails with an [IllegalStateException].
   *
   * Waits a bounded time: a refusal in that time, e.g. for an inactive quest, is a failure; without
   * an answer, e.g. offline, the write stays queued and this returns success, so a later refusal is
   * not reported.
   *
   * @param reservation What to store; its `id`, `createdAt`, `status`, `partyCode` and `approvedAt`
   *   are ignored.
   * @param creatorUid Uid of the explorer making the reservation, who joins its party.
   * @return The new reservation's id, or a failure if the write failed or was refused in time.
   */
  suspend fun createReservation(reservation: Reservation, creatorUid: String): Result<String>

  /**
   * Finds the reservation whose party code an explorer typed, in any case and with spaces, so `7kq
   * m42` finds `7KQM42`. Asks the backend, never a cache, so it only works online. Each explorer
   * may look up [MAX_PARTY_CODE_LOOKUPS] codes in a window of at least an hour.
   *
   * @param code The party code as typed.
   * @return The reservation's id, or a failure: [PartyCodeNotFoundException] if no reservation has
   *   that code or it isn't one, [TooManyPartyCodeLookupsException] after too many lookups, or
   *   another if the backend couldn't be asked. [PartyCodeNotFoundException] is a
   *   [NoSuchElementException], like [updateStatus]'s missing reservation, so check for it first.
   */
  suspend fun findReservationIdByCode(code: String): Result<String>

  /**
   * Reads the reservation [reservationId] and its number of joined members, as an explorer who
   * hasn't joined sees it. Asks the backend, never a cache, so it only works online. The rules let
   * an explorer read any reservation whose id they know, and a venue its own.
   *
   * @param reservationId Id of the reservation, e.g. from [findReservationIdByCode].
   * @return The [PartyPreview], or a failure: [NoSuchElementException] if there is no such
   *   reservation or it can't be mapped, or another if the backend couldn't be asked.
   */
  suspend fun getPartyPreview(reservationId: String): Result<PartyPreview>

  /**
   * Observes the reservations of [venueId]'s quests: the current list, then on every change.
   *
   * @param venueId Id of the venue.
   * @return All of that venue's reservations, whatever their status, in unspecified order.
   * @throws Exception From the flow if the backend stops the listener, e.g. after sign-out.
   *   Collectors must catch it, e.g. with `.catch`, or it crashes their scope.
   */
  fun observeForVenue(venueId: String): Flow<List<Reservation>>

  /**
   * Observes the reservations whose party [uid] joined and didn't withdraw from: the current list,
   * then on every change, including joining or withdrawing.
   *
   * @param uid Uid of the explorer.
   * @return Those reservations, whatever their status, in unspecified order.
   * @throws Exception From the flow if the backend stops the listener, as for [observeForVenue].
   */
  fun observeForExplorer(uid: String): Flow<List<Reservation>>

  /**
   * Moves a reservation to [status]; approving it also sets [Reservation.approvedAt], and nothing
   * else changes. The rules let its venue make any change while it is pending, and its creator only
   * cancel it until the party sends its proof; other members leave via [PartyRepository.withdraw].
   * The fake doesn't check who asks.
   *
   * @param id Id of the reservation.
   * @param status The new status, which [canTransition] must allow.
   * @return Success, or a failure: [NoSuchElementException] if there is no such reservation,
   *   [IllegalStateException] if the change isn't allowed, or another failure, e.g. when approving
   *   a party without its quest's size ([meetsPartySize]).
   */
  suspend fun updateStatus(id: String, status: ReservationStatus): Result<Unit>
}
