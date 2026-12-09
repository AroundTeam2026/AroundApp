// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

/**
 * Remembers, across restarts, whether the explanation before Android's notification permission
 * dialog was answered, "Not now" included, so the app doesn't ask on every launch. People can still
 * turn notifications on from Profile.
 */
interface NotificationPromptStore {
  /** Returns true once the explanation was answered on this phone, either way. */
  suspend fun wasAnswered(): Boolean

  /**
   * Records that the explanation was answered, and returns once that is on disk.
   *
   * @throws java.io.IOException If it couldn't be written. The app then asks again next launch.
   */
  suspend fun markAnswered()
}
