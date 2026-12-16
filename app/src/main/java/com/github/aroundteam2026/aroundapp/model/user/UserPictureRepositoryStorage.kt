// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.user

import android.content.Context
import android.net.Uri
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepositoryStorage
import com.google.firebase.Firebase
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Stores profile pictures under `{folder}/{uid}/{photoId}`, as `storage.rules` lays them out, with
 * [ProofPhotoRepositoryStorage]'s transfer and so its size limit and timeout.
 *
 * @param folder [USER_PICTURES], or [VENUE_PICTURES] for venues, whose id is their owner's uid.
 */
class UserPictureRepositoryStorage(
    context: Context,
    storage: FirebaseStorage = Firebase.storage,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    val folder: String = USER_PICTURES,
) : UserPictureRepository {
  private val transfer =
      ProofPhotoRepositoryStorage(
          context,
          storage,
          ioDispatcher = ioDispatcher,
          folder = folder,
          kind = PROFILE_PICTURE,
      )

  override suspend fun upload(uid: String, photo: Uri): Result<String> = transfer.upload(uid, photo)

  override suspend fun download(location: String): Result<ByteArray> = transfer.download(location)

  companion object {
    /** The folder of users' profile pictures. */
    const val USER_PICTURES = "user-pictures"

    /** The folder of venues' profile pictures. */
    const val VENUE_PICTURES = "venue-pictures"

    /** What error messages call the pictures stored here, users' and venues' alike. */
    private const val PROFILE_PICTURE = "profile picture"
  }
}
