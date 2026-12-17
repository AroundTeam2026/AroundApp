// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStore
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepository

/** [NotificationRegistration] that never registers the phone. */
object SandboxNotificationRegistration : NotificationRegistration {
  override suspend fun register() = Result.success(Unit)

  override suspend fun id() = Result.success("sandbox")
}

/** [NotificationTokenRepository] that saves and deletes nothing. */
object SandboxNotificationTokenRepository : NotificationTokenRepository {
  override suspend fun save(uid: String, token: String) = Result.success(Unit)

  override suspend fun delete(uid: String, token: String) = Result.success(Unit)
}

/** [NotificationPromptStore] whose explanation was answered, so a tutorial never asks. */
object SandboxNotificationPromptStore : NotificationPromptStore {
  override suspend fun wasAnswered() = true

  override suspend fun markAnswered() = Unit
}
