// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

/**
 * Registers the venue's Messages (#873), opened from the Dashboard, which stays the selected tab.
 * Its back button and system back close it, once, as the chat's own close does.
 *
 * @param factory Builds the screen's ViewModel: [VenueMessagesViewModel.factory] in the app, fakes
 *   in tests.
 * @param onOpenChat Opens the chat of the reservation with the given id.
 */
fun NavGraphBuilder.venueMessagesDestination(
    navController: NavController,
    factory: ViewModelProvider.Factory,
    onOpenChat: (reservationId: String) -> Unit,
) {
  composable(Routes.VENUE_MESSAGES) { entry ->
    VenueMessagesScreen(
        viewModel(factory = factory),
        onBack = { navController.close(entry) },
        onOpenChat = onOpenChat,
    )
  }
}

/** Opens the venue's Messages, unless they are open already, e.g. on a fast double tap. */
fun NavController.navigateToVenueMessages() {
  navigate(Routes.VENUE_MESSAGES) { launchSingleTop = true }
}
