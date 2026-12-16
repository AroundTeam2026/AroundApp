// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether someone is signed in. Their role is found separately, see [RoleSessionState]. */
sealed interface SessionState {
  /** The saved session is still being restored. */
  data object Checking : SessionState

  /** No user is signed in. */
  data object SignedOut : SessionState

  /** [userId] is signed in. */
  data class SignedIn(val userId: String) : SessionState
}

/**
 * Follows the sign-in provider's session, which is the only record of who is signed in, and keeps
 * the ViewModels of the signed-in user.
 *
 * @param repository The session source.
 * @param clearCredential Clears the sign-in provider's credential once a signed-in user signs out;
 *   a failure is logged and does not stop later sign-outs from clearing it.
 */
class SessionViewModel(
    repository: AuthRepository,
    private val clearCredential: suspend () -> Unit = {},
) : ViewModel() {
  private val signedInStores = mutableMapOf<String, ViewModelStoreOwner>()

  /**
   * The owner of [userId]'s ViewModels, created the first time and kept through configuration
   * changes.
   *
   * This owner supplies only a ViewModelStore. Callers above the NavHost must provide any required
   * factory and saved-state creation extras.
   */
  internal fun signedInStoreOwner(userId: String): ViewModelStoreOwner =
      signedInStores.getOrPut(userId) {
        object : ViewModelStoreOwner {
          override val viewModelStore = ViewModelStore()
        }
      }

  /**
   * Clears the ViewModels of everyone but [userId], or of everyone when it's null. Called once the
   * new session is composed, so no screen still shown loses its ViewModel.
   */
  internal fun retainSignedInStore(userId: String?) {
    val oldUsers = signedInStores.keys.filter { it != userId }
    oldUsers.forEach { signedInStores.remove(it)?.viewModelStore?.clear() }
  }

  override fun onCleared() {
    retainSignedInStore(null)
  }

  /** The session now; [SessionState.Checking] until the provider has restored it. */
  val uiState: StateFlow<SessionState> =
      repository.currentUserId
          .map { uid -> if (uid == null) SessionState.SignedOut else SessionState.SignedIn(uid) }
          .stateIn(viewModelScope, SharingStarted.Eagerly, SessionState.Checking)

  init {
    viewModelScope.launch {
      var previousUid: String? = null
      repository.currentUserId.collect { uid ->
        if (previousUid != null && uid == null) clearCredentialSafely()
        previousUid = uid
      }
    }
  }

  private suspend fun clearCredentialSafely() {
    try {
      clearCredential()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Credential session cleanup failed", e)
    }
  }

  companion object {
    private const val TAG = "SessionViewModel"

    /**
     * Builds the ViewModel on the [container]'s session, with what clears the provider's
     * credential.
     */
    fun factory(
        container: AppContainer,
        clearCredential: suspend () -> Unit,
    ): ViewModelProvider.Factory = viewModelFactory {
      initializer { SessionViewModel(container.auth, clearCredential) }
    }
  }
}
