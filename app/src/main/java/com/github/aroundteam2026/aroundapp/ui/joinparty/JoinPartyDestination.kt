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
 * Its back arrow and system back close it, back to the screen that opened it, such as the chat. A
 * joined party closes it too, then calls [onJoined], which shows the Quests tab where its quest now
 * is. Each closes only this screen, and only once: a second call, such as the joined party showing
 * again as the screen leaves, does nothing, so it never closes the screen below too.
 *
 * @param navController The explorer's NavHost controller, which the screen is closed through.
 * @param onJoined Called once the screen is closed after a party is joined.
 * @param screen Draws the screen, given the code it opens with, if any, the action that closes it
 *   and the one to call once the party is joined.
 */
fun NavGraphBuilder.joinPartyDestination(
    navController: NavController,
    onJoined: () -> Unit,
    screen: @Composable (code: String?, close: () -> Unit, joined: () -> Unit) -> Unit,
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
    screen(
        entry.arguments?.getString(Routes.PARTY_CODE),
        { navController.close(entry) },
        { if (navController.close(entry)) onJoined() },
    )
  }
}

/** Closes [entry] if it is still the screen shown; returns whether it did. */
private fun NavController.close(entry: NavBackStackEntry): Boolean {
  if (currentBackStackEntry?.id != entry.id) return false
  popBackStack()
  return true
}

/**
 * The Join a party screen.
 *
 * @param close Closes the screen, on its back arrow or system back.
 * @param onJoined Called once the party is joined, to close the screen.
 * @param factory Builds the screen's ViewModel: [JoinPartyViewModel.factory] in the app, fakes in
 *   tests.
 */
@Composable
fun JoinParty(close: () -> Unit, onJoined: () -> Unit, factory: ViewModelProvider.Factory) =
    JoinPartyScreen(viewModel(factory = factory), onBack = close, onJoined = onJoined)

/**
 * Opens the Join a party screen, with [code] filled in if given. A tap that arrives once the screen
 * is open, such as the second of a fast double tap, opens nothing.
 */
fun NavController.navigateToJoinParty(code: String? = null) {
  if (currentDestination?.route == Routes.JOIN_PARTY) return
  navigate(Routes.joinParty(code))
}
