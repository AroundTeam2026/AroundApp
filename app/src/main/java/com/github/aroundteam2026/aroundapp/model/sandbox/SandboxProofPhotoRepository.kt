// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.net.Uri
import com.github.aroundteam2026.aroundapp.model.reservation.PROOF_PHOTO_LIMIT_BYTES
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import java.io.IOException

/**
 * [ProofPhotoRepository] that keeps photos in [photos] instead of uploading them.
 *
 * @param readPhoto Reads a photo from the phone, or throws an [IOException] if it can't.
 */
class SandboxProofPhotoRepository
internal constructor(
    private val photos: SandboxPhotos,
    private val readPhoto: suspend (Uri) -> ByteArray,
) : ProofPhotoRepository {
  override suspend fun upload(reservationId: String, photo: Uri): Result<String> =
      try {
        val bytes = readPhoto(photo)
        require(bytes.size < PROOF_PHOTO_LIMIT_BYTES) {
          "A photo must be under $PROOF_PHOTO_LIMIT_BYTES bytes"
        }
        Result.success(photos.add(reservationId, bytes))
      } catch (e: IOException) {
        Result.failure(e)
      } catch (e: IllegalArgumentException) {
        Result.failure(e)
      }

  override suspend fun download(location: String): Result<ByteArray> = photos.read(location)
}
