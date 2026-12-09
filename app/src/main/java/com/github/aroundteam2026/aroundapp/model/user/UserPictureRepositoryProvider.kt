// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.user

import android.content.Context

/** Builds the app's [UserPictureRepository], so ViewModels never depend on an implementation. */
object UserPictureRepositoryProvider {
  /** The repository of users' profile pictures; any context will do, as it keeps only the app's. */
  fun repository(context: Context): UserPictureRepository = UserPictureRepositoryStorage(context)

  /** The repository of venues' profile pictures, stored apart from users' ones. */
  fun venueRepository(context: Context): UserPictureRepository =
      UserPictureRepositoryStorage(context, folder = UserPictureRepositoryStorage.VENUE_PICTURES)
}
