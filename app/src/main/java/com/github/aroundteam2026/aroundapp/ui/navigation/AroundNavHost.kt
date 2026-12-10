// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost

/**
 * A [NavHost] that switches screens at once, without animation (#855).
 *
 * The library's defaults fade screens over 700 ms and, on a predictive back swipe, shrink the shown
 * screen to 70%. Since the app targets API 36+, Android 15 and later run that predictive back
 * animation by default with gesture navigation; Android 14 only with its developer option.
 *
 * @param navController controls the host's back stack.
 * @param startDestination route of the first screen.
 * @param modifier modifier applied to the host.
 * @param builder registers the host's screens.
 */
@Composable
internal fun AroundNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
    builder: NavGraphBuilder.() -> Unit,
) {
  NavHost(
      navController = navController,
      startDestination = startDestination,
      modifier = modifier,
      enterTransition = { EnterTransition.None },
      exitTransition = { ExitTransition.None },
      popEnterTransition = { EnterTransition.None },
      popExitTransition = { ExitTransition.None },
      predictivePopEnterTransition = { EnterTransition.None },
      predictivePopExitTransition = { ExitTransition.None },
      builder = builder,
  )
}
