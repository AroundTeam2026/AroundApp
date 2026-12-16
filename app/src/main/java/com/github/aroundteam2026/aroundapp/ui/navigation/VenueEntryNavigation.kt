// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileViewModel
import com.github.aroundteam2026.aroundapp.ui.quest.create.CreateQuestViewModel
import com.github.aroundteam2026.aroundapp.ui.review.ReviewProofViewModel
import com.github.aroundteam2026.aroundapp.ui.venue.VenueAreaScreen

/**
 * Draws the area step of onboarding for the venue [venueId].
 *
 * @param venueId id of the venue whose area is set.
 * @param onSaved called once the area is saved.
 * @param onBack called when the venue goes back from the area.
 */
typealias VenueAreaStep =
    @Composable (venueId: String, onSaved: () -> Unit, onBack: () -> Unit) -> Unit

/** The real area step: a [VenueAreaScreen], shared by [VenueEntry] and [VenueEntryNavigation]. */
val defaultVenueAreaStep: VenueAreaStep = { venueId, onSaved, onBack ->
  VenueAreaScreen(venueId, onSaved, onBack)
}

/**
 * Owns the venue onboarding and home graphs inside the authenticated session.
 *
 * Business setup reuses an existing venue instead of overwriting it, and saving its location
 * replaces onboarding with the home, so Back cannot reopen setup. The session gate clears the graph
 * on sign-out, and [VenueEntry] chooses [start] from the venue's saved state. Tests isolate Maps
 * through the location slot, and the form, quest list, dashboard and profile through
 * [createQuestFactory], [venueQuestsFactory], [dashboardFactory] and [venueProfileFactory].
 *
 * @param start where the graph opens: business setup, its area, or the home of a venue already set
 *   up. A venue resuming on its area starts at business setup with the area opened above it.
 * @param navController the graph's controller; [VenueEntry] and tests pass their own to drive it.
 * @param venuePictures stores the venue's picture, from its business details.
 * @param signOutFactory builds the [ProfileViewModel] that signs the venue out; tests pass one on
 *   fakes.
 * @param homeGate wraps the venue's home, e.g. in its first-run pages; nothing by default.
 */
@Composable
fun VenueEntryNavigation(
    authRepository: AuthRepository,
    venueRepository: VenueRepository = LocalAppContainer.current.venues,
    venuePictures: UserPictureRepository,
    locationScreen: VenueAreaStep = defaultVenueAreaStep,
    createQuestFactory: ViewModelProvider.Factory =
        CreateQuestViewModel.factory(LocalAppContainer.current),
    venueQuestsFactory: ViewModelProvider.Factory,
    dashboardFactory: ViewModelProvider.Factory,
    venueProfileFactory: ViewModelProvider.Factory,
    signOutFactory: ViewModelProvider.Factory,
    start: VenueEntryStart = VenueEntryStart.Initialization,
    navController: NavHostController = rememberNavController(),
    homeGate: VenueHomeGate = NO_HOME_GATE,
) {
  val profile: ProfileViewModel = viewModel(factory = signOutFactory)
  AroundNavHost(
      navController,
      startDestination =
          if (start == VenueEntryStart.Home) Routes.VENUE_HOME
          else VenueOnboardingRoutes.INITIALIZATION,
  ) {
    venueOnboardingDestinations(
        navController,
        authRepository,
        venueRepository,
        venuePictures,
        // Setup is the root right after sign-up: Back signs out instead of trapping the owner.
        initializationOnBack = profile::signOut,
    ) { venueId, onBack ->
      locationScreen(
          venueId,
          {
            navController.navigate(Routes.VENUE_HOME) {
              popUpTo(VenueOnboardingRoutes.INITIALIZATION) { inclusive = true }
              launchSingleTop = true
            }
          },
          onBack,
      )
    }
    venueDestinations(
        navController,
        profile::signOut,
        createQuestFactory,
        VenueTabFactories(venueQuestsFactory, dashboardFactory, venueProfileFactory),
        reviewProofFactory = ReviewProofViewModel::factory,
        editQuestFactory = CreateQuestViewModel::factory,
        homeGate = homeGate,
    )
    // Editing from the profile: saving the area returns to the Profile tab
    venueOnboardingDestinations(
        navController,
        authRepository,
        venueRepository,
        venuePictures,
        editing = true,
    ) { venueId, onBack ->
      locationScreen(
          venueId,
          { navController.popBackStack(VenueOnboardingRoutes.EDIT, inclusive = true) },
          onBack,
      )
    }
  }
  // Above the home, e.g. on a half-filled quest form, a tapped notification for the venue opens
  // the home on top, on its Dashboard, so Back returns to the form as it was left (#711). On the
  // home itself VenueHome switches to the Dashboard tab; during onboarding the route waits for it.
  ShowOpenedRoute(
      navController,
      accepts = { it == NotificationRoutes.VENUE_DASHBOARD && navController.isAboveVenueHome() },
  ) {
    navController.navigate(Routes.VENUE_HOME)
  }
  if (start is VenueEntryStart.Area) ResumeOnArea(start.venueId, navController)
}

/** Whether a screen opened from the venue's home, such as its quest form, is shown above it. */
private fun NavHostController.isAboveVenueHome() =
    currentDestination?.route != Routes.VENUE_HOME &&
        runCatching { getBackStackEntry(Routes.VENUE_HOME) }.isSuccess

/**
 * Opens the area of the venue [venueId] above its business name, so Back from the area returns to
 * the saved name, as for a venue that just gave it.
 */
@Composable
private fun ResumeOnArea(venueId: String, navController: NavHostController) {
  // Once only, and not again after recreation: the back stack is saved with the area on top
  var resumed by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    if (!resumed) {
      resumed = true
      navController.navigate(VenueOnboardingRoutes.location(venueId)) { launchSingleTop = true }
    }
  }
}
