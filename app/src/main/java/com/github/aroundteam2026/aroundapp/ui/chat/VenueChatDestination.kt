// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes
import java.time.Clock

/**
 * Registers the venue's chat of a reservation (#874), which takes the reservation's id as
 * [Routes.RESERVATION_ID]. It opens within the venue's tabs, from its Messages, and its back button
 * and system back close it, once, back to the screen that opened it.
 *
 * Its ViewModel is kept per reservation, so opening another chat never reuses this one.
 *
 * @param factory Builds the ViewModel of the reservation with the given id: [venueChatFactory] in
 *   the app, fakes in tests.
 */
fun NavGraphBuilder.venueChatDestination(
    navController: NavController,
    factory: (AppContainer, reservationId: String) -> ViewModelProvider.Factory,
) {
  composable(
      Routes.VENUE_CHAT,
      arguments = listOf(navArgument(Routes.RESERVATION_ID) { type = NavType.StringType }),
  ) { entry ->
    // The route only matches a non-blank id, so the argument is always there
    val reservationId = requireNotNull(entry.arguments?.getString(Routes.RESERVATION_ID))
    VenueChatScreen(
        viewModel(key = reservationId, factory = factory(LocalAppContainer.current, reservationId)),
        onBack = { navController.close(entry) },
        clock = Clock.systemDefaultZone(),
        offline = LocalShowOfflineBanner.current,
        modifier = Modifier.testTag(C.Tag.VENUE_CHAT_SCREEN),
    )
  }
}

/**
 * Opens the venue's chat of the reservation [reservationId]. A call that arrives once a chat is
 * open, such as the second of a fast double tap, opens nothing.
 *
 * @throws IllegalArgumentException if [reservationId] is blank, which no route could match.
 */
fun NavController.navigateToVenueChat(reservationId: String) {
  val route = Routes.venueChat(reservationId)
  if (currentDestination?.route == Routes.VENUE_CHAT) return
  navigate(route)
}
