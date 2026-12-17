// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.model.user.Role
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
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialSessionViewModel
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityViewModel

/** Entry activity: shows the explorer or venue app depending on the signed-in role. */
class MainActivity : ComponentActivity() {
  /** The route of a tapped notification, until the signed-in role's navigation shows it (#711). */
  private val openedRoute = OpenedRoute()

  /** The repositories every screen reads, through [LocalAppContainer]. */
  private val container by lazy { FirebaseAppContainer(applicationContext) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // Registers the phone for notifications at each sign-in; only the first call starts it
    container.startNotificationRegistration()
    // A recreated activity was already shown its route, and kept the screen it led to
    if (savedInstanceState == null) openRouteOf(intent)
    setContent {
      val profile: ProfileViewModel =
          viewModel(factory = ProfileViewModel.factory(container, cancelsProofUploads = true))
      CompositionLocalProvider(
          LocalOpenedRoute provides openedRoute,
          LocalAppContainer provides container,
      ) {
        AroundAppTheme {
          RoleNavigation(
              onSignOut = profile::signOut,
              explorerScreen = { uid ->
                val signOut = {
                  container.forgetRefusedWrites(uid)
                  profile.signOut(hidePresence = true)
                }
                ExplorerProfileSetupGate(uid, signOut) { setup ->
                  // The first-run pages come before the notification explanation, never with it
                  OnboardingGate(uid, Role.EXPLORER) {
                    NotificationPermissionGate(Role.EXPLORER) {
                      AroundApp(
                          explorerUid = uid,
                          onSignOut = signOut,
                          profileScreen = { openHistory ->
                            val visibility: VisibilityViewModel =
                                viewModel(
                                    key = uid,
                                    factory = VisibilityViewModel.factory(container, uid),
                                )
                            ProfileScreen(signOut, setup, visibility, openHistory)
                          },
                      )
                    }
                  }
                }
              },
              venueScreen = { uid ->
                // Above the venue's NavHost, so a second home, opened by a notification, shares
                // them
                val introPages: OnboardingViewModel =
                    viewModel(
                        key = "onboarding-$uid",
                        factory = OnboardingViewModel.factory(container, uid),
                    )
                val tutorials: TutorialSessionViewModel =
                    viewModel(
                        key = "tutorial-$uid",
                        factory =
                            TutorialSessionViewModel.factory(container, uid, applicationContext),
                    )
                NotificationPermissionGate(Role.VENUE) {
                  VenueEntry(
                      uid,
                      onSignOut = { venueSignOut(container, uid, profile::signOut) },
                      // Once the venue is set up, its first-run pages come before its home
                      homeGate = { home ->
                        OnboardingGate(uid, Role.VENUE, introPages, tutorials, home = home)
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
 * Signs the venue [venueUid] out with [signOut], after forgetting the quest writes the [container]
 * remembers of it, so a second venue signing in on the same phone isn't told about a write that
 * wasn't theirs.
 */
internal fun venueSignOut(container: AppContainer, venueUid: String, signOut: () -> Unit) {
  container.forgetRefusedQuestWrites(venueUid)
  signOut()
}
