// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistrationProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRegistrarProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueueProvider
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWritesProvider
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.AroundApp
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalOpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.OpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.RoleNavigation
import com.github.aroundteam2026.aroundapp.ui.navigation.VenueEntry
import com.github.aroundteam2026.aroundapp.ui.notification.NotificationPermissionGate
import com.github.aroundteam2026.aroundapp.ui.onboarding.OnboardingGate
import com.github.aroundteam2026.aroundapp.ui.onboarding.OnboardingViewModel
import com.github.aroundteam2026.aroundapp.ui.profile.ExplorerProfileSetupGate
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileScreen
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileViewModel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityViewModel

/** Entry activity: shows the explorer or venue app depending on the signed-in role. */
class MainActivity : ComponentActivity() {
  /** The route of a tapped notification, until the signed-in role's navigation shows it (#711). */
  private val openedRoute = OpenedRoute()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // Registers the phone for notifications at each sign-in; only the first call starts it
    NotificationTokenRegistrarProvider.registrar.start()
    // A recreated activity was already shown its route, and kept the screen it led to
    if (savedInstanceState == null) openRouteOf(intent)
    setContent {
      val auth = AuthRepositoryProvider.repository
      val proofUploadQueue = remember { ProofUploadQueueProvider.queue(applicationContext) }
      val profile: ProfileViewModel =
          viewModel(
              factory =
                  ProfileViewModel.factory(
                      auth,
                      proofUploadQueue,
                      NotificationTokenRepositoryProvider.repository,
                      NotificationRegistrationProvider.registration,
                      PresenceRepositoryProvider.repository,
                  )
          )
      val pendingRole = remember { PendingRoleStoreSharedPrefs(applicationContext) }
      val users = UserRepositoryProvider.repository
      val pictures = remember { UserPictureRepositoryProvider.repository(applicationContext) }
      val venuePictures = remember {
        UserPictureRepositoryProvider.venueRepository(applicationContext)
      }
      val connectivity = remember { ConnectivityRepositoryProvider.repository(applicationContext) }
      val locations = remember { LocationRepositoryProvider.repository(applicationContext) }
      val notificationPrompt = remember { NotificationPromptStoreSharedPrefs(applicationContext) }
      val onboarding = remember { OnboardingStoreSharedPrefs(applicationContext) }
      val container = remember { FirebaseAppContainer(applicationContext) }
      CompositionLocalProvider(
          LocalOpenedRoute provides openedRoute,
          LocalAppContainer provides container,
      ) {
        AroundAppTheme {
          RoleNavigation(
              authRepository = auth,
              userRepository = users,
              pendingRoleStore = pendingRole,
              onSignOut = profile::signOut,
              explorerScreen = { uid ->
                val signOut = {
                  RefusedWritesProvider.forget(applicationContext, uid)
                  profile.signOut(hidePresence = true)
                }
                ExplorerProfileSetupGate(uid, users, pictures, connectivity, signOut) { setup ->
                  // The first-run pages come before the notification explanation, never with it
                  OnboardingGate(uid, Role.EXPLORER, onboarding) {
                    NotificationPermissionGate(Role.EXPLORER, notificationPrompt) {
                      AroundApp(
                          explorerUid = uid,
                          onSignOut = signOut,
                          profileScreen = { openHistory ->
                            val visibility: VisibilityViewModel =
                                viewModel(
                                    key = uid,
                                    factory =
                                        VisibilityViewModel.factory(
                                            uid,
                                            PresenceRepositoryProvider.repository,
                                            locations,
                                            connectivity,
                                        ),
                                )
                            ProfileScreen(signOut, setup, visibility, openHistory)
                          },
                      )
                    }
                  }
                }
              },
              venueScreen = { uid ->
                // Above the venue's NavHost, so a second home, opened by a notification, shares it
                val introPages: OnboardingViewModel =
                    viewModel(
                        key = "onboarding-$uid",
                        factory = OnboardingViewModel.factory(onboarding, uid),
                    )
                NotificationPermissionGate(Role.VENUE, notificationPrompt) {
                  VenueEntry(
                      uid,
                      auth,
                      VenueRepositoryProvider.repository,
                      onSignOut = { venueSignOut(applicationContext, uid, profile::signOut) },
                      venuePictures = venuePictures,
                      // Once the venue is set up, its first-run pages come before its home
                      homeGate = { home ->
                        OnboardingGate(uid, Role.VENUE, onboarding, introPages, home)
                      },
                  )
                }
              },
          )
        }
      }
    }
  }

  /** A tapped notification brings the open app back here, rather than starting it again (#711). */
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    openRouteOf(intent)
  }

  /**
   * Asks the signed-in role's navigation to show the route a tapped notification put in [intent].
   */
  private fun openRouteOf(intent: Intent?) {
    openedRoute.open(intent)
  }
}

/**
 * Signs the venue [venueUid] out with [signOut], after forgetting the quest writes this phone
 * remembers of it, so a second venue signing in on the same phone isn't told about a write that
 * wasn't theirs.
 */
internal fun venueSignOut(context: Context, venueUid: String, signOut: () -> Unit) {
  RefusedQuestWritesProvider.forget(context, venueUid)
  signOut()
}
