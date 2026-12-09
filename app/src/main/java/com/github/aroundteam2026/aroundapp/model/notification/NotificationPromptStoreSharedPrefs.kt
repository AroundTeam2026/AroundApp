// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import android.content.Context
import com.github.aroundteam2026.aroundapp.model.commitOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [NotificationPromptStore] in the app's private SharedPreferences. The answer is per phone, not
 * per account, as Android's permission is the app's: a second account finds it granted or refused.
 */
class NotificationPromptStoreSharedPrefs(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : NotificationPromptStore {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override suspend fun wasAnswered(): Boolean =
      withContext(ioDispatcher) { prefs.getBoolean(KEY_ANSWERED, false) }

  override suspend fun markAnswered() =
      withContext(ioDispatcher) {
        prefs.edit().putBoolean(KEY_ANSWERED, true).commitOrThrow(WRITE_FAILED)
      }

  companion object {
    /** The preferences file; tests read it to check what reached the disk. */
    const val PREFS_NAME = "notification_prompt"
    private const val KEY_ANSWERED = "answered"
    private const val WRITE_FAILED = "Couldn't record the notification answer"
  }
}
