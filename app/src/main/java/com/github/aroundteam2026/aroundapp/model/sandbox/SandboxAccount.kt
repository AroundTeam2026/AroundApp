// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.net.Uri
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.user.PendingRole
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [AuthRepository] of a tutorial, whose only account is [uid]'s. It starts signed in, and every way
 * to sign in or up leads back to it. Signing out never ends the real session.
 */
class SandboxAuthRepository(private val uid: String) : AuthRepository {
  private val _currentUserId = MutableStateFlow<String?>(uid)
  override val currentUserId: StateFlow<String?> = _currentUserId.asStateFlow()

  override suspend fun signUpWithEmail(email: String, password: String) = signIn()

  override suspend fun signInWithEmail(email: String, password: String) = signIn()

  override suspend fun signInWithGoogle(idToken: String) = signIn()

  override suspend fun signUpWithGoogle(idToken: String) = signIn()

  override fun signOut() {
    _currentUserId.value = null
  }

  private fun signIn(): Result<String> {
    _currentUserId.value = uid
    return Result.success(uid)
  }
}

/** [UserPictureRepository] that stores pictures as a tutorial's proof photos are, in [transfer]. */
class SandboxUserPictureRepository(private val transfer: ProofPhotoRepository) :
    UserPictureRepository {
  override suspend fun upload(uid: String, photo: Uri): Result<String> = transfer.upload(uid, photo)

  override suspend fun download(location: String): Result<ByteArray> = transfer.download(location)
}

/** [OnboardingStore] of a tutorial, which starts after the first-run pages: they were all seen. */
object SandboxOnboardingStore : OnboardingStore {
  override suspend fun wasSeen(uid: String) = true

  override suspend fun markSeen(uid: String) = Unit

  override suspend fun doneVersion(uid: String, tutorialId: String): Int? = null

  override suspend fun markDone(uid: String, tutorialId: String, version: Int) = Unit
}

/** [PendingRoleStore] that lasts as long as the tutorial. */
class SandboxPendingRoleStore : PendingRoleStore {
  private var pending: PendingRole? = null

  override suspend fun load(): PendingRole? = pending

  override suspend fun save(pending: PendingRole) {
    this.pending = pending
  }

  override suspend fun clear() {
    pending = null
  }
}
