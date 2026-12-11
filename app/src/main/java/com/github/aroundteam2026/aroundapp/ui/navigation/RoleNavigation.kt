// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.ProfileSetup
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.auth.RegistrationFlow

/**
 * The app's root: the auth flow while signed out, then the home of the signed-in user's role.
 *
 * [SessionNavigation] decides whether someone is signed in, and [RoleRoutingViewModel] which role
 * they have. Registration and the router share one [ProfileSetup], so the role chosen at sign-up is
 * the one the router saves. MainActivity supplies the repositories and each role's home.
 *
 * @param authRepository The session source, shared with the session gate and registration.
 * @param userRepository Reads and saves the profile whose role selects the destination.
 * @param pendingRoleStore Keeps a registration choice until its profile is saved.
 * @param onSignOut Signs out an account without a role, or whose profile can't be read. Like
 *   `ProfileViewModel.signOut`, it should delete the phone's notification ID first.
 * @param explorerScreen The Explorer home, given the signed-in uid; empty unless given.
 * @param venueScreen The Venue entry, given the signed-in uid, e.g. [VenueEntry]; empty unless
 *   given.
 */
@Composable
fun RoleNavigation(
    authRepository: AuthRepository,
    userRepository: UserRepository,
    pendingRoleStore: PendingRoleStore,
    onSignOut: () -> Unit,
    explorerScreen: @Composable (userId: String) -> Unit = {},
    venueScreen: @Composable (userId: String) -> Unit = {},
) {
  val setup =
      remember(authRepository, userRepository, pendingRoleStore) {
        ProfileSetup(authRepository, userRepository, pendingRoleStore)
      }
  val router: RoleRoutingViewModel =
      viewModel(factory = RoleRoutingViewModel.factory(authRepository, userRepository, setup))
  val state by router.uiState.collectAsStateWithLifecycle()
  SessionNavigation(
      repository = authRepository,
      authFlow = { RegistrationFlow(authRepository, setup, router::retryProfile, onSignOut) },
      mainScreen = { uid ->
        // Session and profile observers can emit on different frames; never show another uid's
        // home.
        val destination =
            when (val resolved = state) {
              is RoleSessionState.SignedIn if resolved.userId == uid ->
                  when (resolved.role) {
                    null -> AppDestination.ROLE_SELECTION
                    Role.EXPLORER -> AppDestination.EXPLORER_HOME
                    Role.VENUE -> AppDestination.VENUE_ENTRY
                  }
              is RoleSessionState.ProfileUnavailable if resolved.userId == uid ->
                  AppDestination.PROFILE_ERROR
              // Checking, signed out, or still resolving the previous session's uid.
              else -> AppDestination.LOADING
            }
        AppRoot(
            destination = destination,
            authFlow = {},
            roleSelection = {
              RegistrationFlow(
                  authRepository,
                  setup,
                  router::retryProfile,
                  onSignOut,
                  completeRegistration = true,
              )
            },
            explorerHome = { explorerScreen(uid) },
            venueEntry = { venueScreen(uid) },
            profileError = { ProfileError(router::retryProfile, onSignOut) },
        )
      },
  )
}

/**
 * Shown when the profile couldn't be read, rather than role selection: the user may already have a
 * role. Trying again keeps them signed in.
 */
@Composable
internal fun ProfileError(onRetry: () -> Unit, onSignOut: () -> Unit) {
  RetryOrSignOut(
      stringResource(R.string.role_profile_error),
      onRetry,
      onSignOut,
      Modifier.testTag(C.Tag.ROLE_PROFILE_ERROR),
  )
}
