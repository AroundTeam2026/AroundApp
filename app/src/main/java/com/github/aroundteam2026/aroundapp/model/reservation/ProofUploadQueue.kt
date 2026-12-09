// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import java.io.File
import kotlinx.coroutines.flow.Flow

/**
 * Queues photo proofs taken offline, to be uploaded and submitted once online, even if the app is
 * closed meanwhile. ViewModels depend on this interface only, so they never import WorkManager.
 */
interface ProofUploadQueue {
  /**
   * Queues [photo] as [reservationId]'s proof, to be uploaded and submitted once online. A
   * reservation has one proof waiting: a new one replaces it and cancels its upload.
   *
   * @param reservationId Id of the approved reservation the photo proves.
   * @param venueId Id of the venue that owns the reservation's quest.
   * @param explorerUid Uid of the party member sending the proof.
   * @param photo The copy kept in app storage, which stays readable after the app is closed.
   * @return Success once the proof is queued, or the failure that kept it from being queued.
   */
  suspend fun enqueue(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      photo: File,
  ): Result<Unit>

  /**
   * The ids of the reservations whose photo proof waits to upload: the current ones, then each
   * change. One leaves once its proof is submitted or [cancel]led, or its upload stops for good,
   * which lists it in [failed] unless its proof is no longer needed.
   */
  val waiting: Flow<Set<String>>

  /**
   * The reservations whose photo proof failed for good, each with why: the current ones, then each
   * change. One isn't listed if its proof is no longer needed: its completion is approved, it was
   * cancelled, or its sender left the party. One leaves once queued again, [cancel]led, or after
   * about a day.
   */
  val failed: Flow<Map<String, UploadFailure>>

  /**
   * The copies the [waiting] and [failed] proofs need now, to upload or [retry] them. Nothing else
   * may delete them meanwhile.
   *
   * @return The copies, or the failure that kept them from being read.
   */
  suspend fun keptPhotos(): Result<Set<File>>

  /**
   * Queues [reservationId]'s failed proof again with the same photo, moving it from [failed] to
   * [waiting]. Only a [UploadFailure.RETRYABLE] failure can pass on a retry.
   *
   * @param reservationId Id of a reservation listed in [failed].
   * @return Success once queued again, or a failure: [NoSuchElementException] without a failed
   *   proof, [IllegalStateException] if it can't be rebuilt, [java.io.FileNotFoundException] if its
   *   photo is no longer kept, or the failure that kept it from being queued.
   */
  suspend fun retry(reservationId: String): Result<Unit>

  /**
   * Cancels [reservationId]'s waiting or failed proof, if any, and deletes its copy, e.g. once the
   * reservation is cancelled or left, since the rules would refuse its upload.
   *
   * @param reservationId Id of the reservation whose proof to cancel.
   * @return Success once no proof of [reservationId] is waiting or failed, including when none was,
   *   or the failure that kept it from being cancelled.
   */
  suspend fun cancel(reservationId: String): Result<Unit>

  /**
   * Cancels every waiting or failed proof and deletes their copies, e.g. at sign-out, since each
   * keeps its sender's uid and the rules would then refuse its upload.
   *
   * @return Success once no proof is waiting or failed, including when none was, or the failure
   *   that kept them from being cancelled.
   */
  suspend fun cancelAll(): Result<Unit>
}
