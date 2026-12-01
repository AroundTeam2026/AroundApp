// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import android.content.Context
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [OnboardingStore] kept in the app's private SharedPreferences, one key per explorer.
 *
 * It needs no network, so the pages work offline, and it survives restarts and signing out.
 */
class OnboardingStoreSharedPrefs(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : OnboardingStore {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override suspend fun wasSeen(uid: String): Boolean =
      withContext(ioDispatcher) { prefs.getBoolean(key(uid), false) }

  override suspend fun markSeen(uid: String) =
      withContext(ioDispatcher) {
        // Not the KTX edit {}: it drops commit()'s result, which is how a failed write shows
        if (!prefs.edit().putBoolean(key(uid), true).commit()) {
          throw IOException("Couldn't record that the first-run pages were seen")
        }
      }

  private fun key(uid: String) = "seen_$uid"

  companion object {
    /** The preferences file; tests read it to check what reached the disk. */
    const val PREFS_NAME = "onboarding"
  }
}
