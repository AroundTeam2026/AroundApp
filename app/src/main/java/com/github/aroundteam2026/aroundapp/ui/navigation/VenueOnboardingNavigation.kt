// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.venue.VenueInitializationScreen
import com.github.aroundteam2026.aroundapp.ui.venue.VenueInitializationViewModel

/**
 * Routes of the venue's two setup steps, its business details and then its area: once for the setup
 * after sign-up, and once for editing them later.
 */
object VenueOnboardingRoutes {
  /** The first step of setup: the business details. */
  const val INITIALIZATION = "venue_initialization"

  /** The second step: the area of one venue. Build the route with [location]. */
  const val LOCATION = "venue_location/{venueId}"

  /** The route to the location step of the venue [venueId], encoded so any id fits. */
  fun location(venueId: String): String = "venue_location/${android.net.Uri.encode(venueId)}"

  /** The business details again, opened from "Edit details" on the venue's Profile tab. */
  const val EDIT = "venue_edit"

  /** The area again, opened from [EDIT]. */
  const val EDIT_LOCATION = "venue_edit_location/{venueId}"
}

/** Opens the venue's details for editing, from "Edit details" on its Profile tab. */
fun NavHostController.navigateToVenueEdit() {
  navigate(VenueOnboardingRoutes.EDIT) { launchSingleTop = true }
}

/**
 * Opens the first step of the venue's setup. Only tests call it: in the app, [VenueEntryNavigation]
 * starts its graph on that step.
 */
fun NavHostController.navigateToVenueInitialization() {
  navigate(VenueOnboardingRoutes.INITIALIZATION) { launchSingleTop = true }
}

/**
 * Registers the two steps of the venue's setup, its business details and then its area, in the
 * venue's NavHost.
 *
 * The details' ViewModel belongs to their back-stack entry, so what was typed and the saved venue
 * are still there when the user comes back from the area, and coming back doesn't open the area
 * again.
 *
 * @param pictures stores the venue's picture.
 * @param initializationOnBack what Back does on the details: returns to the screen before by
 *   default, but signs out during setup, which has none. Null hides the arrow and leaves Back to
 *   the system.
 * @param editing registers the steps on their own routes, to edit an existing venue from its
 *   profile.
 * @param locationScreen draws the area step, given the venue's id and what returns to the details.
 */
fun NavGraphBuilder.venueOnboardingDestinations(
    navController: NavHostController,
    authRepository: AuthRepository,
    venueRepository: VenueRepository,
    pictures: UserPictureRepository,
    initializationOnBack: (() -> Unit)? = { navController.popBackStack() },
    editing: Boolean = false,
    locationScreen: @Composable (venueId: String, onBack: () -> Unit) -> Unit,
) {
  val start = if (editing) VenueOnboardingRoutes.EDIT else VenueOnboardingRoutes.INITIALIZATION
  val location =
      if (editing) VenueOnboardingRoutes.EDIT_LOCATION else VenueOnboardingRoutes.LOCATION
  composable(start) { entry ->
    val initializationViewModel =
        viewModel<VenueInitializationViewModel>(viewModelStoreOwner = entry) {
          VenueInitializationViewModel(authRepository, venueRepository, pictures, editing = editing)
        }
    VenueInitializationScreen(
        viewModel = initializationViewModel,
        onBack = initializationOnBack,
        onContinueToLocation = { venueId ->
          navController.navigate(location.replace("{venueId}", android.net.Uri.encode(venueId))) {
            launchSingleTop = true
          }
        },
    )
  }
  composable(
      location,
      arguments = listOf(navArgument("venueId") { type = NavType.StringType }),
  ) { entry ->
    locationScreen(requireNotNull(entry.arguments?.getString("venueId"))) {
      navController.popBackStack()
    }
  }
}
