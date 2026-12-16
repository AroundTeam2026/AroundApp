// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PartyCodeNotFoundException
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.party.normalizePartyCode
import com.github.aroundteam2026.aroundapp.model.reservation.PartyPreview
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import kotlinx.coroutines.flow.Flow

/**
 * [ReservationRepository] of a tutorial, on the bookings of [world]. Looking up party codes has no
 * limit: there are no real parties to find by guessing.
 */
class SandboxReservationRepository(private val world: SandboxWorld) : ReservationRepository {
  override suspend fun createReservation(
      reservation: Reservation,
      creatorUid: String,
  ): Result<String> = world.book(reservation, creatorUid)

  override suspend fun findReservationIdByCode(code: String): Result<String> = runCatching {
    val normalized = normalizePartyCode(code) ?: throw PartyCodeNotFoundException(code)
    world.state.value.reservations.find { it.partyCode == normalized }?.id
        ?: throw PartyCodeNotFoundException(normalized)
  }

  override suspend fun getPartyPreview(reservationId: String): Result<PartyPreview> = runCatching {
    val now = world.state.value
    PartyPreview(now.reservation(reservationId), now.joinedCount(reservationId))
  }

  override fun observeForVenue(venueId: String): Flow<List<Reservation>> = world.observe {
    it.reservations.filter { reservation -> reservation.venueId == venueId }
  }

  override fun observeForExplorer(uid: String): Flow<List<Reservation>> = world.observe {
    it.reservations.filter { reservation -> it.member(reservation.id, uid)?.isJoined == true }
  }

  override suspend fun updateStatus(id: String, status: ReservationStatus): Result<Unit> =
      world.changeBooking(id, status)
}
