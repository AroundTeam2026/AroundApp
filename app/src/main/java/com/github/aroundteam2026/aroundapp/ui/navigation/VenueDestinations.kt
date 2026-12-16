// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.ui.quest.create.CreateQuestViewModel
import com.github.aroundteam2026.aroundapp.ui.quest.create.createQuestDestination
import com.github.aroundteam2026.aroundapp.ui.quest.create.editQuestDestination
import com.github.aroundteam2026.aroundapp.ui.quest.create.navigateToCreateQuest
import com.github.aroundteam2026.aroundapp.ui.quest.create.navigateToEditQuest
import com.github.aroundteam2026.aroundapp.ui.review.defaultReviewProofFactory
import com.github.aroundteam2026.aroundapp.ui.review.navigateToReviewProof
import com.github.aroundteam2026.aroundapp.ui.review.reviewProofDestination

/**
 * Builds the ViewModels of the venue home's tabs, kept together so [venueDestinations] stays short.
 *
 * @property quests builds the Quests tab's ViewModel.
 * @property dashboard builds the Dashboard tab's ViewModel.
 * @property profile builds the Profile tab's ViewModel.
 */
class VenueTabFactories(
    val quests: ViewModelProvider.Factory,
    val dashboard: ViewModelProvider.Factory,
    val profile: ViewModelProvider.Factory,
)

/**
 * Registers the venue home and the screens it opens, in the venue's NavHost. Those screens are
 * shown full screen above the home, so that their own bottom bars don't sit on the home's tabs.
 *
 * The home keeps its tabs' back stack while the form is open, so closing the form, or saving its
 * quest, returns to the Quests tab it was opened from. Tapping a quest there opens the same form to
 * edit it, and returns likewise. Tapping a proof on the dashboard opens the Review proof screen,
 * and leaving it returns to the dashboard.
 *
 * @param navController the venue's NavHost, between the home and the screens above it.
 * @param onSignOut signs the venue out, from the Profile tab.
 * @param createQuestFactory builds the create-quest form's ViewModel; tests pass one on fakes.
 * @param tabFactories build the ViewModels of the home's tabs; tests pass ones on fakes.
 * @param editQuestFactory builds the edit-quest form's ViewModel for a quest's id; tests pass one
 *   on fakes.
 * @param reviewProofFactory builds the Review proof screen's ViewModel for a completion's id; tests
 *   pass one on fakes.
 * @param homeGate wraps the venue's home, e.g. in its first-run pages; nothing by default.
 */
fun NavGraphBuilder.venueDestinations(
    navController: NavHostController,
    onSignOut: () -> Unit,
    createQuestFactory: ViewModelProvider.Factory,
    tabFactories: VenueTabFactories,
    reviewProofFactory: (AppContainer, String) -> ViewModelProvider.Factory =
        ::defaultReviewProofFactory,
    editQuestFactory: (AppContainer, String) -> ViewModelProvider.Factory =
        CreateQuestViewModel::factory,
    homeGate: VenueHomeGate = NO_HOME_GATE,
) {
  composable(Routes.VENUE_HOME) {
    homeGate {
      VenueHome(
          onCreateQuest = navController::navigateToCreateQuest,
          onEditQuest = navController::navigateToEditQuest,
          onSignOut = onSignOut,
          venueQuestsFactory = tabFactories.quests,
          dashboardFactory = tabFactories.dashboard,
          onOpenProof = navController::navigateToReviewProof,
          venueProfileFactory = tabFactories.profile,
          onEditDetails = navController::navigateToVenueEdit,
      )
    }
  }
  // By route: a second tap on X during the form's exit fade must not also pop the home
  createQuestDestination(
      onClose = { navController.popBackStack(Routes.CREATE_QUEST, inclusive = true) },
      factory = createQuestFactory,
  )
  // By route too: the form also closes itself once its changes are saved
  editQuestDestination(
      onClose = { navController.popBackStack(Routes.EDIT_QUEST, inclusive = true) },
      factory = editQuestFactory,
  )
  // By route too: the screen also closes itself once the proof is reviewed
  reviewProofDestination(
      onClose = { navController.popBackStack(Routes.REVIEW_PROOF, inclusive = true) },
      factory = reviewProofFactory,
  )
}

/** Shows the venue's `home`, or something before it, such as its first-run pages. */
typealias VenueHomeGate = @Composable (home: @Composable () -> Unit) -> Unit

/** Shows the venue's home as it is. */
val NO_HOME_GATE: VenueHomeGate = { home -> home() }
