// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** Reads and writes [Completion]s. ViewModels depend on this interface only. */
interface CompletionRepository {
  /**
   * Stores the party's pending proof for [reservationId] under [completionId], dated by the
   * repository, replacing a pending or rejected one. The rules only let a joined member submit.
   *
   * Waits a bounded time: a refusal in that time is a failure; without an answer, e.g. offline, the
   * write stays queued and this returns [WriteConfirmation.QUEUED]; a later refusal isn't reported.
   *
   * @param reservationId Id of the approved reservation the proof belongs to.
   * @param venueId Id of the venue that owns the reservation's quest.
   * @param explorerUid Uid of the party member submitting the proof.
   * @param proof What the member submits.
   * @param proofId Stable submission id: retries reuse it and new proofs get a fresh one, so the
   *   venue is notified once per proof.
   * @return Whether the server confirmed the write, or a failure: [IllegalStateException] if the
   *   completion is approved, which is final, or the write's failure.
   */
  suspend fun submit(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      proof: Proof,
      proofId: String = UUID.randomUUID().toString(),
  ): Result<WriteConfirmation>

  /**
   * Observes the completions of [venueId]'s quests: the current list, then on every change.
   *
   * @param venueId Id of the venue.
   * @return All of that venue's completions, whatever their status, in unspecified order.
   * @throws Exception From the flow if the backend stops the listener, e.g. after sign-out.
   *   Collectors must catch it, e.g. with `.catch`, or it crashes their scope.
   */
  fun observeForVenue(venueId: String): Flow<List<Completion>>

  /**
   * Observes the completion of [reservationId] for its party: the current list, then on every
   * change and when the server confirms this device's write ([Completion.pendingWrite]). The rules
   * only let the party's joined members run it; a venue uses [observeForVenue].
   *
   * @param reservationId Id of the reservation.
   * @return All of that reservation's completions, whatever their status, in unspecified order.
   * @throws Exception From the flow if the backend stops the listener, as for [observeForVenue].
   */
  fun observeForReservation(reservationId: String): Flow<List<Completion>>

  /**
   * Moves a pending or rejected completion to [CompletionStatus.APPROVED], removing any reject
   * reason and changing nothing else. The rules only let the completion's venue do so.
   *
   * @param id Id of the completion.
   * @return Success, or a failure: [NoSuchElementException] if there is no such completion,
   *   [IllegalStateException] if [canTransition] forbids the change, or the write's failure.
   */
  suspend fun approve(id: String): Result<Unit>

  /**
   * Moves a pending completion to [CompletionStatus.REJECTED] with [reason], which the explorer
   * sees, changing nothing else. The rules only let the completion's venue do so.
   *
   * @param id Id of the completion.
   * @param reason Why the venue rejects the proof: not blank, at most [MAX_REJECT_REASON_LENGTH]
   *   characters, checked before any backend request.
   * @return Success, or a failure: [IllegalArgumentException] if [reason] is invalid,
   *   [NoSuchElementException] if there is no such completion, [IllegalStateException] if
   *   [canTransition] forbids the change, or the write's failure.
   */
  suspend fun reject(id: String, reason: String): Result<Unit>

  /**
   * Observes the completions of every reservation in [reservationIds]: once each has been read,
   * then on every change. By default it combines [observeForReservation]; an implementation may use
   * fewer queries.
   *
   * @return The completions, in unspecified order; at once an empty list if there are no ids.
   * @throws Exception From the flow if any reservation's listener fails.
   */
  fun observeForReservations(reservationIds: Collection<String>): Flow<List<Completion>> {
    val ids = reservationIds.distinct()
    if (ids.isEmpty()) return flowOf(emptyList())
    return combine(ids.map(::observeForReservation)) { it.toList().flatten() }
  }
}
