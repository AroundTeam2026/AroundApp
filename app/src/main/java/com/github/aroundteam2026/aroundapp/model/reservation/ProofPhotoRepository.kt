// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import android.net.Uri

/** A proof photo must be smaller than this many bytes (5 MB), as `storage.rules` require. */
const val PROOF_PHOTO_LIMIT_BYTES = 5 * 1024 * 1024

/**
 * Uploads the photos explorers submit as [Proof.Photo], and downloads them for the venue and the
 * party. ViewModels depend on this interface only.
 */
interface ProofPhotoRepository {
  /**
   * Uploads [photo] as a new proof photo of [reservationId] and returns its `gs://` location, which
   * [Proof.Photo] stores and which, unlike a download URL, is only read through the rules.
   *
   * Only a joined member of the approved reservation may upload, and a refusal repeats on every
   * retry. Each call uploads a new photo. Fails offline, unlike a Firestore write, and waits a
   * bounded time; cancelling the caller cancels the upload.
   *
   * @param reservationId Id of the approved reservation the photo proves; not blank, without `/`.
   * @param photo The photo, smaller than [PROOF_PHOTO_LIMIT_BYTES] and still readable: after the
   *   app was closed or the photo deleted, it must be picked again.
   * @return The location, or a failure: [IllegalArgumentException] if an argument is invalid, or if
   *   [photo] can't be read or the upload is refused, fails or times out.
   */
  suspend fun upload(reservationId: String, photo: Uri): Result<String>

  /**
   * Downloads the whole proof photo at [location], in a new array on every call, with a bounded
   * wait. The rules only let the reservation's venue and its party's joined members read it.
   *
   * @param location The photo's `gs://` location, from [upload] and stored in [Proof.Photo].
   * @return The photo's bytes, or a failure: [IllegalArgumentException] if [location] isn't in this
   *   repository's bucket, [NoSuchElementException] if no photo is there, or if the read is
   *   refused, fails or times out.
   */
  suspend fun download(location: String): Result<ByteArray>
}
