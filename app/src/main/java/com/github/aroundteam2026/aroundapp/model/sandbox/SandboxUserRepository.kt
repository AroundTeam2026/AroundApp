// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import kotlinx.coroutines.flow.Flow

/** [UserRepository] of a tutorial, on the profiles of [world]. */
class SandboxUserRepository(private val world: SandboxWorld) : UserRepository {
  override fun observeUser(uid: String): Flow<User?> = world.observe { it.user(uid) }

  override suspend fun getUser(uid: String): User? = world.state.value.user(uid)

  override suspend fun createUser(user: User): Result<Unit> = world.write {
    check(it.user(user.uid) == null) { "User ${user.uid} already exists" }
    it.copy(users = it.users + user)
  }

  override suspend fun setRole(uid: String, role: Role): Result<Unit> =
      updateExisting(uid) {
        check(it.role == null) { "User $uid already has a role" }
        it.copy(role = role)
      }

  override suspend fun updateProfile(
      uid: String,
      displayName: String,
      pictureUrl: String?,
  ): Result<Unit> =
      updateExisting(uid) { it.copy(displayName = displayName, pictureUrl = pictureUrl) }

  /** Applies [change] to the profile of [uid], or refuses the write if there is none. */
  private fun updateExisting(uid: String, change: (User) -> User): Result<Unit> = world.write {
    requireNotNull(it.user(uid)) { "No user with uid $uid" }
    it.copy(users = it.users.replace({ user -> user.uid == uid }, change))
  }

  private fun SandboxSnapshot.user(uid: String) = users.find { it.uid == uid }
}
