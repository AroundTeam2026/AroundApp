// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.Clock

/**
 * The rows the quest history shows (#739): the quests whose proof the venue approved, the most
 * recently completed first, ties going to the smallest id. The overview already knows them, so the
 * history is a view of it.
 */
internal fun completedRows(rows: List<OverviewRow>): List<OverviewRow> =
    rows
        .filter { it.status == OverviewRowStatus.COMPLETED }
        .sortedWith(compareByDescending<OverviewRow> { it.completedAt }.thenBy { it.reservationId })

/** The quest history showing what [viewModel] holds; see [HistoryContent]. */
@Composable
fun HistoryScreen(
    viewModel: OverviewViewModel,
    onBack: () -> Unit,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  HistoryContent(state, onBack, onOpenQuest, viewModel::retry, Clock.systemDefaultZone())
}

/**
 * The explorer's completed quests, opened from their Profile: a back arrow, the title, then the
 * [completedRows] of [state], as cards of the Quests tab.
 *
 * @param onBack Returns to the Profile.
 * @param onOpenQuest Opens the details of this quest on its venue's page, when its card is tapped.
 * @param onRetry Called when the explorer taps "Try again" after a failure.
 * @param clock Tells the day each quest was completed.
 */
@Composable
fun HistoryContent(
    state: OverviewUiState,
    onBack: () -> Unit,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onRetry: () -> Unit,
    clock: Clock,
) {
  Column(
      Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .testTag(C.Tag.HISTORY_SCREEN)
  ) {
    Column(
        Modifier.padding(
            start = AroundSpacing.ScreenHorizontal,
            end = AroundSpacing.ScreenHorizontal,
            top = AroundSpacing.SectionGap,
        )
    ) {
      OutlinedIconButton(
          onClick = onBack,
          modifier = Modifier.size(BACK_SIZE).testTag(C.Tag.HISTORY_BACK),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Icon(
            painterResource(R.drawable.ic_chevron_left),
            stringResource(R.string.profile_edit_back),
        )
      }
      Spacer(Modifier.size(AroundSpacing.HeadingGap))
      Text(
          stringResource(R.string.history_title),
          Modifier.semantics { heading() },
          color = MaterialTheme.colorScheme.onBackground,
          style = AroundTextStyles.PageTitle,
      )
    }
    OverviewBody(
        state.copy(rows = completedRows(state.rows)),
        onOpenQuest,
        onRetry,
        clock,
        // A completed quest can't be cancelled, and its proof was approved, so not sent again
        onCancel = {},
        onSendNewProof = { _, _ -> },
        onRetryProof = {},
        emptyTitle = R.string.history_empty_title,
        emptyBody = R.string.history_empty_body,
        failed = R.string.history_failed,
    )
  }
}

/**
 * Registers the quest history, drawn by [screen] given what closes it. Its back arrow closes only
 * this screen, and only once, so a double tap never closes the Profile below too.
 */
fun NavGraphBuilder.historyDestination(
    navController: NavController,
    screen: @Composable (close: () -> Unit) -> Unit,
) {
  composable(Routes.HISTORY) { entry ->
    screen { if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack() }
  }
}

/** Opens the quest history, unless it is already open, as after a fast double tap. */
fun NavController.navigateToHistory() {
  if (currentDestination?.route != Routes.HISTORY) navigate(Routes.HISTORY)
}

private val BACK_SIZE = 44.dp
