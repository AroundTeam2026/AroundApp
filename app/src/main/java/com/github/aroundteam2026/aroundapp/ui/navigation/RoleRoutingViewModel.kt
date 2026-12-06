// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> (KDoc reformatting)
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.user.ProfileSetup
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update

/** Who is signed in and with which role, which decides the home [RoleNavigation] shows. */
sealed interface RoleSessionState {
  /** The session and role are still being resolved. */
  data object Checking : RoleSessionState

  /** No user is signed in. */
  data object SignedOut : RoleSessionState

  /** [userId] is signed in. Without a [role], as without a profile, they have to pick one. */
  data class SignedIn(val userId: String, val role: Role? = null) : RoleSessionState

  /** [userId]'s profile couldn't be read, which must never be taken for a missing role. */
  data class ProfileUnavailable(val userId: String) : RoleSessionState
}

/**
 * Finds the role of the signed-in user, and starts over when the account changes.
 *
 * For each account it first calls [ProfileSetup.finish], which saves a role chosen at registration,
 * then reads the profile until it has a role. It stops there: a role never changes once saved, and
 * a later read failure must not replace the home already shown.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoleRoutingViewModel(
    private val authRepository: AuthRepository,
    userRepository: UserRepository,
    profileSetup: ProfileSetup,
) : ViewModel() {
  private val retry = MutableStateFlow(0L)
  /** The session and role now; [RoleNavigation] observes it. */
  val uiState: StateFlow<RoleSessionState> =
      // Each retry re-emits the uid, so transformLatest restarts profile resolution.
      combine(authRepository.currentUserId, retry) { uid, _ -> uid }
          .transformLatest { uid ->
            if (uid == null) {
              emit(RoleSessionState.SignedOut)
            } else {
              emit(RoleSessionState.Checking)
              val profile: Flow<RoleSessionState> = flow {
                profileSetup.finish().getOrThrow()
                // Roles are write-once: a later listener failure must not replace a resolved home.
                emitAll(
                    userRepository.observeUser(uid).transformWhile { user ->
                      emit(RoleSessionState.SignedIn(uid, user?.role))
                      user?.role == null
                    }
                )
              }
              emitAll(
                  profile.catch {
                    Log.w(TAG, "Resolving the signed-in profile failed", it)
                    emit(RoleSessionState.ProfileUnavailable(uid))
                  }
              )
            }
          }
          .stateIn(viewModelScope, SharingStarted.Eagerly, RoleSessionState.Checking)

  /** Retries profile resolution without discarding the provider's authenticated session. */
  fun retryProfile() {
    retry.update { it + 1 }
  }

  /** Ends the session when the profile cannot be resolved. */
  fun signOut() = authRepository.signOut()

  companion object {
    private const val TAG = "RoleRoutingViewModel"

    /** Builds the ViewModel on its repositories and the [profileSetup] registration also uses. */
    fun factory(
        authRepository: AuthRepository,
        userRepository: UserRepository,
        profileSetup: ProfileSetup,
    ): ViewModelProvider.Factory = viewModelFactory {
      initializer { RoleRoutingViewModel(authRepository, userRepository, profileSetup) }
    }
  }
}
