// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Profile session actions; navigation observes the repository's session state.
 *
 * @param proofUploadQueue The explorer's proofs queued offline, cancelled at sign-out since each
 *   keeps the uid of the explorer who queued it; null for a venue, which queues none.
 * @param notificationTokens where this phone's notification ID is saved for the user, deleted at
 *   sign-out so the next user of the phone doesn't get their notifications.
 * @param notificationRegistration gives this phone's notification ID.
 * @param presence where the explorer is shown to other explorers, hidden at sign-out so they don't
 *   stay visible after leaving. Only [signOut] with `hidePresence` uses it, as venues are never
 *   shown.
 */
class ProfileViewModel(
    private val repository: AuthRepository,
    private val proofUploadQueue: ProofUploadQueue?,
    private val notificationTokens: NotificationTokenRepository,
    private val notificationRegistration: NotificationRegistration,
    private val presence: PresenceRepository,
) : ViewModel() {
  /**
   * Cancels every queued proof, then deletes this phone's notification ID and, when [hidePresence],
   * hides the explorer from other explorers, both at once and while still signed in, since only the
   * user may delete their own token and presence; then ends the shared auth session, and the
   * session observer returns navigation to auth. A failure of any of them is logged and doesn't
   * keep the user signed in, and neither does this ViewModel being cleared while it waits.
   *
   * Offline, a delete only returns once the connection is back, so both wait at most
   * [SIGN_OUT_TIMEOUT_MS]. An explorer who signs out offline then stays visible until their
   * presence ends, at most a day later.
   *
   * @param hidePresence Whether the user may be shown to other explorers, i.e. is an explorer.
   */
  fun signOut(hidePresence: Boolean = false) {
    viewModelScope.launch {
      try {
        proofUploadQueue?.cancelAll()?.onFailure {
          Log.w(TAG, "Cancelling the queued proofs at sign-out failed", it)
        }
        val uid = repository.currentUserId.value ?: return@launch
        coroutineScope {
          launch {
            attemptBeforeSignOut("Deleting the phone's notification ID") { deletePhoneToken(uid) }
          }
          if (hidePresence) {
            launch { attemptBeforeSignOut("Hiding the explorer") { presence.hide(uid) } }
          }
        }
      } finally {
        repository.signOut()
      }
    }
  }

  /** Deletes this phone's notification ID for [uid], failing without the ID. */
  private suspend fun deletePhoneToken(uid: String): Result<Unit> =
      notificationRegistration
          .id()
          .fold({ id -> notificationTokens.delete(uid, id) }, { Result.failure(it) })

  /** Runs [action] for at most [SIGN_OUT_TIMEOUT_MS], logging when [what] timed out or failed. */
  private suspend fun attemptBeforeSignOut(what: String, action: suspend () -> Result<Unit>) {
    val result = withTimeoutOrNull(SIGN_OUT_TIMEOUT_MS) { action() }
    when {
      result == null -> Log.w(TAG, "$what at sign-out timed out")
      result.isFailure -> Log.w(TAG, "$what at sign-out failed", result.exceptionOrNull())
    }
  }

  companion object {
    private const val TAG = "ProfileViewModel"

    /**
     * How long sign-out waits for this phone's notification ID to be deleted and the explorer to be
     * hidden, in milliseconds.
     */
    @VisibleForTesting internal const val SIGN_OUT_TIMEOUT_MS = 2_000L

    /**
     * Supplies the repository, queue, notification and presence interfaces when Compose creates
     * this ViewModel; a venue passes null for the queue.
     */
    fun factory(
        repository: AuthRepository,
        proofUploadQueue: ProofUploadQueue?,
        notificationTokens: NotificationTokenRepository,
        notificationRegistration: NotificationRegistration,
        presence: PresenceRepository,
    ): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        ProfileViewModel(
            repository,
            proofUploadQueue,
            notificationTokens,
            notificationRegistration,
            presence,
        )
      }
    }
  }
}
