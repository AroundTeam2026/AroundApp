// Co-authored-by: OpenAI Codex
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

package com.github.aroundteam2026.aroundapp.model.user

import kotlinx.coroutines.flow.Flow

/** Reads and writes [User] profiles. A user's role can be assigned once and never changes. */
interface UserRepository {
  /** Emits the current profile and subsequent changes, or null when [uid] does not exist. */
  fun observeUser(uid: String): Flow<User?>

  /** Returns the profile for [uid], or null when it does not exist. */
  suspend fun getUser(uid: String): User?

  /**
   * Creates [user]. Fails with [IllegalStateException] if its uid already exists, without replacing
   * it.
   */
  suspend fun createUser(user: User): Result<Unit>

  /**
   * Assigns [role] to [uid]. Fails with [IllegalArgumentException] if the user doesn't exist, or
   * [IllegalStateException] if they already have a role.
   */
  suspend fun setRole(uid: String, role: Role): Result<Unit>

  /**
   * Updates only the profile's name and picture; a null [pictureUrl] removes the picture. Fails
   * with [IllegalArgumentException] for a missing user. The Firestore implementation requires a
   * connection to complete its transaction.
   */
  suspend fun updateProfile(uid: String, displayName: String, pictureUrl: String?): Result<Unit>
}
