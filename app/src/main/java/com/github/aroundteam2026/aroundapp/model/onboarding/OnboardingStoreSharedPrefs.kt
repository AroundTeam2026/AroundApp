// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import android.content.Context
import com.github.aroundteam2026.aroundapp.model.commitOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [OnboardingStore] kept in the app's private SharedPreferences, one key per account, and one per
 * tutorial it finished.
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
        prefs
            .edit()
            .putBoolean(key(uid), true)
            .commitOrThrow("Couldn't record that the first-run pages were seen")
      }

  override suspend fun doneVersion(uid: String, tutorialId: String): Int? =
      withContext(ioDispatcher) {
        val key = doneKey(uid, tutorialId)
        if (prefs.contains(key)) prefs.getInt(key, 0) else null
      }

  override suspend fun markDone(uid: String, tutorialId: String, version: Int) =
      withContext(ioDispatcher) {
        prefs
            .edit()
            .putInt(doneKey(uid, tutorialId), version)
            .commitOrThrow("Couldn't record that the tutorial was finished")
      }

  private fun key(uid: String) = "seen_$uid"

  private fun doneKey(uid: String, tutorialId: String) = "done_${uid}_$tutorialId"

  companion object {
    /** The preferences file; tests read it to check what reached the disk. */
    const val PREFS_NAME = "onboarding"
  }
}
