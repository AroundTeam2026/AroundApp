// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.ReservationChatRoute
import com.github.aroundteam2026.aroundapp.ui.chat.explorerChatFactory
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes

private const val TAG = "VenuePageDestination"

/**
 * Registers a venue's page, which takes the venue's id as [Routes.VENUE_ID] and, optionally, the
 * quest whose details it opens at once as [Routes.QUEST_ID], or the quest it scrolls to and picks
 * as [Routes.FOCUS_QUEST_ID].
 *
 * @param onBack Called when the explorer taps the page's back arrow.
 * @param onSubmitProof Opens the proof form of an approved reservation, given its id and the
 *   venue's name.
 * @param page Draws the page of the venue with the given id, opening the details of the given quest
 *   if any, scrolled to the given quest to focus if any, with [onBack] as its back action and
 *   [onSubmitProof] as what its "Submit proof" button opens.
 */
fun NavGraphBuilder.venuePageDestination(
    onBack: () -> Unit,
    onSubmitProof: (reservationId: String, venueName: String) -> Unit,
    page:
        @Composable
        (
            venueId: String,
            questId: String?,
            focusQuestId: String?,
            onBack: () -> Unit,
            onSubmitProof: (reservationId: String, venueName: String) -> Unit,
        ) -> Unit,
) {
  composable(
      Routes.VENUE_PAGE,
      arguments =
          listOf(
              navArgument(Routes.VENUE_ID) { type = NavType.StringType },
              navArgument(Routes.QUEST_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
              },
              navArgument(Routes.FOCUS_QUEST_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
              },
          ),
  ) { entry ->
    // The route only matches a non-blank id, so the argument is always there
    val venueId = requireNotNull(entry.arguments?.getString(Routes.VENUE_ID))
    val arguments = entry.arguments
    page(
        venueId,
        arguments?.getString(Routes.QUEST_ID),
        arguments?.getString(Routes.FOCUS_QUEST_ID),
        onBack,
        onSubmitProof,
    )
  }
}

/**
 * A venue's page as the app shows it to the explorer [explorerUid], with the app's repositories.
 * Once a reservation is approved, its quest's details have a Messages tab with the reservation's
 * chat.
 *
 * @param questId A quest of the venue whose details the page opens at once, or null.
 * @param focusQuestId A quest of the venue the page scrolls to and picks, or null.
 * @param onSubmitProof Opens the proof form of an approved reservation, given its id and the
 *   venue's name.
 */
@Composable
fun VenuePage(
    venueId: String,
    questId: String?,
    focusQuestId: String?,
    explorerUid: String,
    onBack: () -> Unit,
    onSubmitProof: (reservationId: String, venueName: String) -> Unit,
) =
    VenuePageScreen(
        viewModel(
            factory =
                VenuePageViewModel.factory(
                    LocalAppContainer.current,
                    venueId,
                    explorerUid,
                    questId,
                    focusQuestId,
                )
        ),
        onBack,
        onSubmitProof,
        chat = { ReservationChatRoute(it, explorerChatFactory(LocalAppContainer.current, it)) },
    )

/**
 * Opens the page of the venue with [venueId], with the details of its quest [questId] open if
 * given, or scrolled to its quest [focusQuestId] if given. Not single-top, so opening another
 * venue's page from a venue's page stacks it, and Back returns to the first venue.
 *
 * A blank [venueId] matches no page, so it opens nothing and is logged instead of crashing.
 */
fun NavController.navigateToVenuePage(
    venueId: String,
    questId: String? = null,
    focusQuestId: String? = null,
) {
  if (venueId.isBlank()) {
    Log.w(TAG, "Not opening a venue page: the venue id is blank")
    return
  }
  navigate(Routes.venuePage(venueId, questId, focusQuestId))
}
