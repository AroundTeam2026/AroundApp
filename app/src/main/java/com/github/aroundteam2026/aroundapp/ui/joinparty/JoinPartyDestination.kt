// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.joinparty

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

/**
 * Registers the Join a party screen, which opens from the Quests tab, or from a party code tapped
 * in a chat with that code as [Routes.PARTY_CODE].
 *
 * Its back arrow, system back and a joined party all close it, back to the screen that opened it.
 * Each closes only this screen, and only once: a second call, such as the joined party showing
 * again as the screen leaves, does nothing, so it never closes the screen below too.
 *
 * @param navController The explorer's NavHost controller, which the screen is closed through.
 * @param screen Draws the screen, given the code it opens with, if any, and the action that closes
 *   it.
 */
fun NavGraphBuilder.joinPartyDestination(
    navController: NavController,
    screen: @Composable (code: String?, close: () -> Unit) -> Unit,
) {
  composable(
      Routes.JOIN_PARTY,
      arguments =
          listOf(
              navArgument(Routes.PARTY_CODE) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
              }
          ),
  ) { entry ->
    screen(entry.arguments?.getString(Routes.PARTY_CODE)) { navController.close(entry) }
  }
}

/** Pops [entry], unless it isn't the screen on top any more because it was closed already. */
private fun NavController.close(entry: NavBackStackEntry) {
  if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/**
 * The Join a party screen.
 *
 * @param close Closes the screen, on its back arrow, system back, or once the party is joined.
 * @param factory Builds the screen's ViewModel: [JoinPartyViewModel.factory] in the app, fakes in
 *   tests.
 */
@Composable
fun JoinParty(close: () -> Unit, factory: ViewModelProvider.Factory) =
    JoinPartyScreen(viewModel(factory = factory), onBack = close, onJoined = close)

/**
 * Opens the Join a party screen, with [code] filled in if given. A tap that arrives once the screen
 * is open, such as the second of a fast double tap, opens nothing.
 */
fun NavController.navigateToJoinParty(code: String? = null) {
  if (currentDestination?.route == Routes.JOIN_PARTY) return
  navigate(Routes.joinParty(code))
}
