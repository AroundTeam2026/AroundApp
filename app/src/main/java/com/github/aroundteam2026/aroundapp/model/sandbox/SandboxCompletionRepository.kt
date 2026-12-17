// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import kotlinx.coroutines.flow.Flow

/**
 * [CompletionRepository] of a tutorial, on the proofs of [world]. Its writes are confirmed at once,
 * so no completion ever has [Completion.pendingWrite] set.
 */
class SandboxCompletionRepository(private val world: SandboxWorld) : CompletionRepository {
  /** [proofId] is ignored: it only keeps the server from notifying a venue twice. */
  override suspend fun submit(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      proof: Proof,
      proofId: String,
  ): Result<WriteConfirmation> =
      world.submitProof(reservationId, venueId, explorerUid, proof).map {
        WriteConfirmation.CONFIRMED
      }

  override fun observeForVenue(venueId: String): Flow<List<Completion>> = world.observe {
    it.completions.filter { completion -> completion.venueId == venueId }
  }

  override fun observeForReservation(reservationId: String): Flow<List<Completion>> =
      world.observe {
        it.completions.filter { completion -> completion.reservationId == reservationId }
      }

  override suspend fun approve(id: String): Result<Unit> = world.approveProof(id)

  override suspend fun reject(id: String, reason: String): Result<Unit> =
      world.rejectProof(id, reason)
}
