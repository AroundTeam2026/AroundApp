// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistrationProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.auth.AuthScreen
import com.github.aroundteam2026.aroundapp.ui.auth.AuthViewModel
import com.github.aroundteam2026.aroundapp.ui.auth.clearGoogleCredential
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileViewModel

/**
 * Shows a spinner while the session is read, then [authFlow] or, once signed in, [mainScreen].
 *
 * What a user left open belongs to their session. Their saved screen state and ViewModels survive
 * the activity being recreated, e.g. by a rotation, but are dropped at sign-out or when the account
 * changes, so the next user never sees them. There is no back stack between the two flows: Back
 * can't return to the one that was left.
 *
 * @param repository The session source.
 * @param sessionViewModel Follows the session and keeps the signed-in user's ViewModels.
 * @param mainScreen Draws the signed-in app, given the uid. [RoleNavigation] passes one that picks
 *   the role's home; the default is the explorer's, whatever the role.
 * @param authFlow Draws the signed-out app. [RoleNavigation] passes the registration flow; the
 *   default only signs in or up, without saving a role.
 */
@Composable
fun SessionNavigation(
    repository: AuthRepository,
    sessionViewModel: SessionViewModel = run {
      val context = LocalContext.current.applicationContext
      viewModel(factory = SessionViewModel.factory(repository) { clearGoogleCredential(context) })
    },
    mainScreen: @Composable (userId: String) -> Unit = { userId ->
      val profileViewModel: ProfileViewModel =
          viewModel(
              factory =
                  ProfileViewModel.factory(
                      repository,
                      proofUploadQueue = null,
                      NotificationTokenRepositoryProvider.repository,
                      NotificationRegistrationProvider.registration,
                      PresenceRepositoryProvider.repository,
                  )
          )
      AroundApp(explorerUid = userId, onSignOut = profileViewModel::signOut)
    },
    authFlow: @Composable () -> Unit = {
      val connectivity = ConnectivityRepositoryProvider.repository(LocalContext.current)
      val authViewModel: AuthViewModel =
          viewModel(factory = AuthViewModel.factory(repository, connectivity))
      AuthScreen(authViewModel)
    },
) {
  val state by sessionViewModel.uiState.collectAsStateWithLifecycle()
  val savedFlows = rememberSaveableStateHolder()
  var savedUserId by rememberSaveable { mutableStateOf<String?>(null) }
  if (state != SessionState.Checking) {
    val userId = (state as? SessionState.SignedIn)?.userId
    SideEffect {
      sessionViewModel.retainSignedInStore(userId)
      if (savedUserId != userId) {
        savedUserId?.let(savedFlows::removeState)
        savedUserId = userId
      }
    }
  }
  val destination =
      when (state) {
        SessionState.Checking -> AppDestination.LOADING
        SessionState.SignedOut -> AppDestination.AUTH
        // Either role: this slot holds mainScreen, which picks the role's home itself
        is SessionState.SignedIn -> AppDestination.EXPLORER_HOME
      }
  AppRoot(
      destination = destination,
      authFlow = authFlow,
      explorerHome = {
        val session = state as SessionState.SignedIn
        key(session.userId) {
          CompositionLocalProvider(
              LocalViewModelStoreOwner provides sessionViewModel.signedInStoreOwner(session.userId)
          ) {
            savedFlows.SaveableStateProvider(session.userId) { mainScreen(session.userId) }
          }
        }
      },
      roleSelection = {},
      venueEntry = {},
      profileError = {},
  )
}
