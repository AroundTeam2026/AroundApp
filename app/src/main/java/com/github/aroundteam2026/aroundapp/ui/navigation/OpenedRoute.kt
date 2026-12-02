// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState

/**
 * The route of the notification tapped last (#711), until the screen it names is shown.
 * MainActivity opens it; the signed-in role's navigation shows the screen and clears it, so one tap
 * shows it once, even after the screen is left and drawn again.
 */
@Stable
class OpenedRoute {
  /** The route waiting to be shown, one of NotificationRoutes, or null. */
  var route by mutableStateOf<String?>(null)
    private set

  /** Asks to show [route], for a tapped notification. */
  fun open(route: String) {
    this.route = route
  }

  /** Forgets the route: it was shown, or no screen that could show it is left. */
  fun clear() {
    route = null
  }
}

/** The app's [OpenedRoute]. MainActivity provides its own; without it, no route is ever opened. */
val LocalOpenedRoute = staticCompositionLocalOf { OpenedRoute() }

/**
 * Calls [show] when a tapped notification's route is one [accepts] says [navController]'s screens
 * show, then clears it. A route no screen accepts waits, e.g. for the venue's home after its
 * onboarding, but is dropped once these screens leave, e.g. at sign-out: whoever signs in next
 * mustn't be shown it.
 */
@Composable
internal fun ShowOpenedRoute(
    navController: NavHostController,
    accepts: (String) -> Boolean,
    show: () -> Unit,
) {
  val opened = LocalOpenedRoute.current
  val route = opened.route
  // Navigating fails until the NavHost has set its graph and shown its first screen
  val ready = navController.currentBackStackEntryAsState().value != null
  LaunchedEffect(route, ready) {
    if (ready && route != null && accepts(route)) {
      show()
      opened.clear()
    }
  }
  DisposableEffect(opened) { onDispose { opened.clear() } }
}
