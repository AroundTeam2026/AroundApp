// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_REJECT_REASON_LENGTH
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.canTransition
import com.github.aroundteam2026.aroundapp.model.reservation.completionId

// What the server does about proofs: who may send and answer one, as firestore.rules decide. The
// user's screens reach these through SandboxCompletionRepository and SandboxProofUploadQueue; a
// tutorial's actors call them directly, as the other side.

/**
 * The party member [explorerUid] sends [proof] for the approved booking [reservationId] at
 * [venueId]. It replaces the party's pending or rejected proof, whoever sent it.
 *
 * @return Success, or a failure: [NoSuchElementException] if there is no such booking or its quest
 *   is missing, or [IllegalStateException] if it isn't an approved one of [venueId], [explorerUid]
 *   isn't in its party, its quest asks for another type of proof, or the venue approved one.
 */
fun SandboxWorld.submitProof(
    reservationId: String,
    venueId: String,
    explorerUid: String,
    proof: Proof,
): Result<Unit> {
  val sent =
      Completion(
          id = completionId(reservationId),
          reservationId = reservationId,
          venueId = venueId,
          explorerUid = explorerUid,
          proof = proof,
          status = CompletionStatus.PENDING,
          rejectReason = null,
          submittedAt = now(),
      )
  return write { world ->
    val reservation = world.reservation(reservationId)
    check(reservation.status == ReservationStatus.APPROVED && reservation.venueId == venueId) {
      "$reservationId isn't an approved reservation of $venueId"
    }
    check(world.member(reservationId, explorerUid)?.isJoined == true) {
      "$explorerUid isn't in the party of $reservationId"
    }
    check(proof.type == world.requireQuest(reservation.questId).proofType) {
      "Quest ${reservation.questId} doesn't ask for a ${proof.type} proof"
    }
    val replaced = world.completions.find { it.id == sent.id }
    check(replaced == null || canTransition(replaced.status, CompletionStatus.PENDING)) {
      "The proof of $reservationId is already approved"
    }
    world.copy(completions = world.completions.filter { it.id != sent.id } + sent)
  }
}

/**
 * The venue approves the pending or rejected proof [completionId], which is then final.
 *
 * @return Success, or a failure: [NoSuchElementException] if there is no such proof, or
 *   [IllegalStateException] if it is already approved.
 */
fun SandboxWorld.approveProof(completionId: String): Result<Unit> =
    answerProof(completionId, CompletionStatus.APPROVED, reason = null)

/**
 * The venue rejects the pending proof [completionId] with [reason]; the party can send another.
 *
 * @return Success, or a failure: [IllegalArgumentException] if [reason] is blank or longer than
 *   [MAX_REJECT_REASON_LENGTH], [NoSuchElementException] if there is no such proof, or
 *   [IllegalStateException] if it isn't pending.
 */
fun SandboxWorld.rejectProof(completionId: String, reason: String): Result<Unit> =
    answerProof(completionId, CompletionStatus.REJECTED, reason)

private fun SandboxWorld.answerProof(
    completionId: String,
    status: CompletionStatus,
    reason: String?,
): Result<Unit> = write { world ->
  require(reason == null || (reason.isNotBlank() && reason.length <= MAX_REJECT_REASON_LENGTH)) {
    "A reason must have 1 to $MAX_REJECT_REASON_LENGTH characters"
  }
  val current =
      world.completions.find { it.id == completionId }
          ?: throw NoSuchElementException("No completion with id $completionId")
  check(canTransition(current.status, status)) { "${current.status} cannot become $status" }
  val answered = current.copy(status = status, rejectReason = reason)
  world.copy(completions = world.completions.replace({ it.id == completionId }) { answered })
}
