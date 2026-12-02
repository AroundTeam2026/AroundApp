// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory [ProofUploadQueue] for tests. Each queued proof is recorded in [queued] and its
 * reservation listed in [waiting] until a test calls [finish], as if its upload ended, [fail], as
 * if it failed for good, which lists it in [failed] until [retry] queues it again, or until it is
 * [cancel]led, or all are by [cancelAll]. Nothing is uploaded. Not thread-safe; use one instance
 * per test.
 */
class FakeProofUploadQueue : ProofUploadQueue {
  /**
   * Simulates a proof that can't be queued, so callers' error paths can be tested. While non-null,
   * [enqueue] returns `Result.failure(forcedFailure)` and queues nothing. Set it back to null to
   * make it succeed again.
   */
  var forcedFailure: Throwable? = null

  /**
   * Simulates a proof that can't be cancelled. While non-null, [cancel] returns
   * `Result.failure(cancelFailure)`, as does [cancelAll], and cancels nothing. Set it back to null
   * to make it succeed.
   */
  var cancelFailure: Throwable? = null

  /**
   * Simulates kept photos that can't be read. While non-null, [keptPhotos] returns
   * `Result.failure(keptPhotosFailure)`. Set it back to null to make it succeed.
   */
  var keptPhotosFailure: Throwable? = null

  /** The reservation ids [cancel] cancelled, in order, including ones with nothing waiting. */
  val cancelled: List<String>
    get() = cancelledIds.toList()

  private val cancelledIds = mutableListOf<String>()

  /** How many times [cancelAll] cancelled every waiting proof. */
  var cancelAllCount: Int = 0
    private set

  /** Every proof queued, in order, including the ones a later proof replaced. */
  val queued: List<QueuedProof>
    get() = recorded.toList()

  private val recorded = mutableListOf<QueuedProof>()

  private val waitingIds = MutableStateFlow<Set<String>>(emptySet())

  override val waiting: Flow<Set<String>> = waitingIds

  private val failures = MutableStateFlow<Map<String, UploadFailure>>(emptyMap())

  override val failed: Flow<Map<String, UploadFailure>> = failures

  /**
   * The photo last queued for each reservation in [waiting] or [failed]. Fails with
   * [keptPhotosFailure] if it is set.
   */
  override suspend fun keptPhotos(): Result<Set<File>> {
    keptPhotosFailure?.let {
      return Result.failure(it)
    }
    val kept = waitingIds.value + failures.value.keys
    return Result.success(
        recorded
            .filter { it.reservationId in kept }
            .associateBy { it.reservationId }
            .values
            .mapTo(mutableSetOf()) { it.photo }
    )
  }

  /**
   * Records the proof and lists [reservationId] in [waiting], removing it from [failed]. Fails with
   * [forcedFailure] if it is set. A proof queued again for [reservationId] replaces the waiting
   * one, as [ProofUploadQueue] describes.
   */
  override suspend fun enqueue(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      photo: File,
  ): Result<Unit> {
    forcedFailure?.let {
      return Result.failure(it)
    }
    recorded += QueuedProof(reservationId, venueId, explorerUid, photo)
    failures.update { it - reservationId }
    waitingIds.update { it + reservationId }
    return Result.success(Unit)
  }

  /**
   * Queues [reservationId]'s failed proof again, recording it in [queued] with the same arguments,
   * as [enqueue] does. Fails with a [NoSuchElementException] if [reservationId] isn't [failed], a
   * [FileNotFoundException] if it failed with [UploadFailure.PHOTO_MISSING], or [forcedFailure] if
   * it is set, changing nothing.
   */
  override suspend fun retry(reservationId: String): Result<Unit> {
    if (failures.value[reservationId] == UploadFailure.PHOTO_MISSING) {
      return Result.failure(FileNotFoundException("The photo of $reservationId is gone"))
    }
    val proof =
        recorded
            .lastOrNull { it.reservationId == reservationId }
            ?.takeIf { reservationId in failures.value }
            ?: return Result.failure(NoSuchElementException("No failed proof for $reservationId"))
    return enqueue(proof.reservationId, proof.venueId, proof.explorerUid, proof.photo)
  }

  /**
   * Records [reservationId] in [cancelled] and removes it from [waiting] and [failed]. Fails with
   * [cancelFailure] if it is set.
   */
  override suspend fun cancel(reservationId: String): Result<Unit> {
    cancelFailure?.let {
      return Result.failure(it)
    }
    cancelledIds += reservationId
    waitingIds.update { it - reservationId }
    failures.update { it - reservationId }
    return Result.success(Unit)
  }

  /**
   * Counts the call in [cancelAllCount] and empties [waiting] and [failed]. Fails with
   * [cancelFailure] if it is set.
   */
  override suspend fun cancelAll(): Result<Unit> {
    cancelFailure?.let {
      return Result.failure(it)
    }
    cancelAllCount++
    waitingIds.value = emptySet()
    failures.value = emptyMap()
    return Result.success(Unit)
  }

  /** Ends [reservationId]'s upload, whether it was submitted or stopped: it leaves [waiting]. */
  fun finish(reservationId: String) {
    waitingIds.update { it - reservationId }
  }

  /**
   * Fails [reservationId]'s upload for good because of [failure]: it leaves [waiting] and is listed
   * in [failed].
   */
  fun fail(reservationId: String, failure: UploadFailure = UploadFailure.RETRYABLE) {
    finish(reservationId)
    failures.update { it + (reservationId to failure) }
  }

  /** A proof [enqueue] queued, with the arguments it was given. */
  data class QueuedProof(
      val reservationId: String,
      val venueId: String,
      val explorerUid: String,
      val photo: File,
  )
}
