// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * [ProofUploadQueue] that submits each photo to [world] at once, so none ever waits or fails later.
 *
 * @param io Where photos are read and deleted, off the main thread.
 */
class SandboxProofUploadQueue(
    private val world: SandboxWorld,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ProofUploadQueue {
  override val waiting: Flow<Set<String>> = MutableStateFlow(emptySet())

  override val failed: Flow<Map<String, UploadFailure>> = MutableStateFlow(emptyMap())

  /** Submits [photo], then deletes it as `ProofUploadWorker` does; it stays if this fails. */
  override suspend fun enqueue(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      photo: File,
  ): Result<Unit> {
    val bytes =
        try {
          withContext(io) { photo.readBytes() }
        } catch (e: IOException) {
          return Result.failure(e)
        }
    val proof = Proof.Photo(world.proofPhotos.add(reservationId, bytes))
    return world.submitProof(reservationId, venueId, explorerUid, proof).onSuccess {
      withContext(io) { if (!photo.delete()) Log.w(TAG, "Couldn't delete a sent photo's copy") }
    }
  }

  /**
   * Always a failure, never an empty set: the photos' folder is the real app's too, and a screen
   * deletes the old copies there that aren't listed here. The copies the real queue still has to
   * upload would be lost; when this fails, the screen deletes none.
   */
  override suspend fun keptPhotos(): Result<Set<File>> =
      Result.failure(
          UnsupportedOperationException("A tutorial can't tell which photos the app needs")
      )

  override suspend fun retry(reservationId: String): Result<Unit> =
      Result.failure(NoSuchElementException("No failed proof for $reservationId"))

  override suspend fun cancel(reservationId: String): Result<Unit> = Result.success(Unit)

  override suspend fun cancelAll(): Result<Unit> = Result.success(Unit)

  private companion object {
    const val TAG = "SandboxProofUploadQueue"
  }
}
