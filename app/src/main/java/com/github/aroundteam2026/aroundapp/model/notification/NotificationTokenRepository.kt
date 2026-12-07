// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

/**
 * Stores this phone's token, its Firebase Installation ID ([NotificationRegistration.id]), under
 * its user, so the Cloud Functions can notify each of that user's phones through FCM's `fids`.
 *
 * Only the user writes and deletes their tokens; the app never reads them. Both calls wait for the
 * server, so offline they hang until the connection is back: sign-out mustn't block on them.
 */
interface NotificationTokenRepository {
  /**
   * Saves [token] for [uid] at users/{uid}/tokens/{token}; saving it again keeps one document.
   * Fails with [IllegalArgumentException] if [uid] or [token] is blank or contains a slash.
   */
  suspend fun save(uid: String, token: String): Result<Unit>

  /**
   * Deletes it, e.g. at sign-out. Deleting a token that isn't saved succeeds. Fails with
   * [IllegalArgumentException] if [uid] or [token] is blank or contains a slash.
   */
  suspend fun delete(uid: String, token: String): Result<Unit>
}

/**
 * Checks that [uid] and [token] can each name one document: not blank and without a slash, which
 * would turn the id into a path, e.g. to another user's tokens.
 *
 * @throws IllegalArgumentException If either can't.
 */
internal fun requireTokenPath(uid: String, token: String) {
  require(uid.isNotBlank() && '/' !in uid) { "Invalid user id" }
  require(token.isNotBlank() && '/' !in token) { "Invalid notification token" }
}
