// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.review

import android.util.Log
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.notification.NotificationChannelKind
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPoster
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

private const val TAG = "ReviewProofDestination"

/**
 * Registers the Review proof screen, which takes the completion's id as [Routes.COMPLETION_ID].
 *
 * @param onClose Returns to the dashboard: on Back, and once the proof is reviewed.
 * @param factory Builds the screen's ViewModel for a completion's id; tests pass one on fakes.
 */
fun NavGraphBuilder.reviewProofDestination(
    onClose: () -> Unit,
    factory: (AppContainer, String) -> ViewModelProvider.Factory,
) {
  composable(
      Routes.REVIEW_PROOF,
      arguments = listOf(navArgument(Routes.COMPLETION_ID) { type = NavType.StringType }),
  ) { entry ->
    // The route only matches a non-blank id, so the argument is always there
    val completionId = requireNotNull(entry.arguments?.getString(Routes.COMPLETION_ID))
    // The venue now sees the proof, so its notification goes: the next proof rings again (#754)
    val context = LocalContext.current
    LaunchedEffect(completionId) {
      // Its subject is the reservation, whose id a completion's is (completionId in Completion.kt)
      NotificationPoster(context).dismiss(completionId, NotificationChannelKind.PROOFS_TO_REVIEW)
    }
    // Keyed by the proof: single-top compares the route pattern, so two quick taps on different
    // proofs could otherwise keep the first proof's ViewModel
    ReviewProofScreen(
        viewModel(key = completionId, factory = factory(LocalAppContainer.current, completionId)),
        onBack = onClose,
    )
  }
}

/**
 * Builds the factory of the [ReviewProofViewModel] of the proof [completionId], with the app's
 * repositories: what the app passes to [reviewProofDestination].
 */
internal fun defaultReviewProofFactory(container: AppContainer, completionId: String) =
    ReviewProofViewModel.factory(container, completionId)

/**
 * Opens the Review proof screen of the completion [completionId], without stacking it again if a
 * double tap already opened it.
 *
 * A blank [completionId] matches no route, so it opens nothing and is logged instead of crashing.
 */
fun NavController.navigateToReviewProof(completionId: String) {
  if (completionId.isBlank()) {
    Log.w(TAG, "Not opening a proof to review: the completion id is blank")
    return
  }
  navigate(Routes.reviewProof(completionId)) { launchSingleTop = true }
}
