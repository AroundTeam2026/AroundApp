// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.CenteredInScreen
import com.github.aroundteam2026.aroundapp.ui.CenteredMessage
import com.github.aroundteam2026.aroundapp.ui.FullHeightScrollColumn
import com.github.aroundteam2026.aroundapp.ui.LoadFailed
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.AroundHeader
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import java.time.Clock

/**
 * The overview of the quests the explorer [explorerUid] accepted, which the Quests tab shows, with
 * the app's repositories. It is the tab's own screen rather than a route, so the Quests tab stays
 * selected while it is shown.
 *
 * @param onOpenQuest Opens the details of this quest on its venue's page, when its card is tapped.
 * @param onJoinParty Opens the screen where the explorer joins a friend's party by its code.
 * @param onSendNewProof Opens the proof form of the reservation with this id, at the venue with
 *   this name, to replace the party's proof.
 * @param showOfflineBanner Shows the offline banner under the title; by default, while the shell
 *   says the device is offline.
 */
@Composable
fun OverviewScreen(
    explorerUid: String,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onJoinParty: () -> Unit,
    onSendNewProof: (reservationId: String, venueName: String) -> Unit,
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) =
    OverviewScreen(
        viewModel(factory = OverviewViewModel.factory(LocalAppContainer.current, explorerUid)),
        onOpenQuest,
        onJoinParty,
        onSendNewProof,
        showOfflineBanner = showOfflineBanner,
    )

/** The overview showing what [viewModel] holds; see the other [OverviewScreen]. */
@Composable
fun OverviewScreen(
    viewModel: OverviewViewModel,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onJoinParty: () -> Unit,
    onSendNewProof: (reservationId: String, venueName: String) -> Unit,
    modifier: Modifier = Modifier,
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  OverviewContent(
      state,
      onOpenQuest,
      viewModel::retry,
      viewModel::cancel,
      onJoinParty,
      onSendNewProof,
      modifier,
      showOfflineBanner = showOfflineBanner,
      onRetryProof = viewModel::retryProof,
  )
}

/**
 * Stateless overview, as the Figma frame "Explorer quests · accepted": the [AroundHeader], the
 * title, then what [state] says it can show of the quests still to do,
 * [OverviewUiState.activeRows]; the completed ones are in the quest history. It sits inside the
 * app's scaffold, which already keeps it clear of the system bars.
 *
 * @param onOpenQuest Opens the details of this quest on its venue's page, when its card is tapped.
 * @param onRetry Called when the explorer taps "Try again" after a failure.
 * @param onCancel Cancels the reservation with this id, once the explorer has confirmed on its
 *   card.
 * @param onJoinParty Called when the explorer taps "Join a party", beside the title.
 * @param onSendNewProof Called with the reservation's id and its venue's name when the explorer
 *   taps "Send new proof" on a card whose proof the venue hasn't approved.
 * @param clock Tells which day is today, and the time zone the slots are written in.
 * @param showOfflineBanner Shows the offline banner under the title.
 * @param onRetryProof Called with the reservation's id when the explorer taps "Try again" on a card
 *   whose proof wasn't sent.
 */
@Composable
fun OverviewContent(
    state: OverviewUiState,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onRetry: () -> Unit,
    onCancel: (reservationId: String) -> Unit,
    onJoinParty: () -> Unit,
    onSendNewProof: (reservationId: String, venueName: String) -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
    showOfflineBanner: Boolean = false,
    onRetryProof: (reservationId: String) -> Unit = {},
) {
  Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    AroundHeader()
    Title(state, onJoinParty)
    if (showOfflineBanner) {
      OfflineBanner(
          Modifier.padding(
              horizontal = AroundSpacing.ScreenHorizontal,
              vertical = AroundSpacing.Medium,
          )
      )
    }
    OverviewBody(
        state,
        state.activeRows,
        onOpenQuest,
        onRetry,
        clock,
        onCancel,
        onSendNewProof,
        onRetryProof,
        emptyTitle = R.string.overview_empty_title,
        emptyBody = R.string.overview_empty_body,
        failed = R.string.overview_failed,
    )
  }
}

/**
 * What [state] says can be shown below a title: a progress indicator, [failed] with "Try again",
 * the empty state saying [emptyTitle] and [emptyBody], or a card per row of [rows]. Shared by the
 * overview, which shows the active rows, and the quest history, which shows the completed rows, so
 * has nothing to cancel or send again.
 */
@Composable
internal fun OverviewBody(
    state: OverviewUiState,
    rows: List<OverviewRow>,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onRetry: () -> Unit,
    clock: Clock,
    onCancel: (reservationId: String) -> Unit,
    onSendNewProof: (reservationId: String, venueName: String) -> Unit,
    onRetryProof: (reservationId: String) -> Unit,
    @StringRes emptyTitle: Int,
    @StringRes emptyBody: Int,
    @StringRes failed: Int,
) =
    when (state.status) {
      OverviewStatus.LOADING ->
          CenteredInScreen { CircularProgressIndicator(Modifier.testTag(C.Tag.OVERVIEW_LOADING)) }
      OverviewStatus.FAILED ->
          CenteredInScreen {
            LoadFailed(
                stringResource(failed),
                onRetry,
                Modifier.testTag(C.Tag.OVERVIEW_FAILED),
                messageModifier = Modifier.fillMaxWidth(),
                retryModifier = Modifier.testTag(C.Tag.OVERVIEW_RETRY),
            )
          }
      OverviewStatus.LOADED ->
          if (rows.isEmpty()) {
            FullHeightScrollColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = AroundSpacing.ScreenHorizontal),
                verticalArrangement = Arrangement.Center,
            ) { maxHeight ->
              Empty(emptyTitle, emptyBody, illustrated = maxHeight >= ILLUSTRATED_MIN_HEIGHT)
            }
          } else Rows(state, rows, onOpenQuest, onCancel, onSendNewProof, onRetryProof, clock)
    }

/** "My quests", and how many are still to do once there are some, with the Join a party button. */
@Composable
private fun Title(state: OverviewUiState, onJoinParty: () -> Unit) {
  Row(
      Modifier.fillMaxWidth()
          .padding(
              start = AroundSpacing.ScreenHorizontal,
              end = AroundSpacing.ScreenHorizontal,
              top = AroundSpacing.ExtraLarge,
          ),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
        Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
    ) {
      Text(
          stringResource(R.string.overview_title),
          Modifier.semantics { heading() }.testTag(C.Tag.OVERVIEW_TITLE),
          color = MaterialTheme.colorScheme.onBackground,
          style = AroundTextStyles.PageTitle,
      )
      val count = state.activeRows.size
      if (state.status == OverviewStatus.LOADED && count > 0) {
        Text(
            pluralStringResource(R.plurals.overview_count, count, count),
            Modifier.testTag(C.Tag.OVERVIEW_COUNT),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = AroundTextStyles.InlineBody,
        )
      }
    }
    JoinPartyButton(onJoinParty)
  }
}

/** The lavender pill that opens the Join a party screen, as in the Figma frame. */
@Composable
private fun JoinPartyButton(onClick: () -> Unit) {
  Box(
      Modifier.minimumInteractiveComponentSize()
          .clip(AroundPillShape)
          .clickable(role = Role.Button, onClick = onClick)
          .testTag(C.Tag.OVERVIEW_JOIN_PARTY),
      contentAlignment = Alignment.Center,
  ) {
    Row(
        Modifier.background(AroundTheme.colors.lavender, AroundPillShape)
            .padding(
                start = AroundSpacing.Medium,
                end = AroundSpacing.InsetPadding,
                top = AroundSpacing.CompactGap,
                bottom = AroundSpacing.CompactGap,
            ),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
          painterResource(R.drawable.ic_group_add),
          contentDescription = null,
          Modifier.size(JOIN_ICON_SIZE),
          tint = AroundTheme.colors.accentText,
      )
      Text(
          stringResource(R.string.overview_join_party),
          color = AroundTheme.colors.accentText,
          style = AroundTextStyles.FieldLabel,
      )
    }
  }
}

/** The [rows] of [state], one card each, in their order. */
@Composable
private fun Rows(
    state: OverviewUiState,
    rows: List<OverviewRow>,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    onCancel: (reservationId: String) -> Unit,
    onSendNewProof: (reservationId: String, venueName: String) -> Unit,
    onRetryProof: (reservationId: String) -> Unit,
    clock: Clock,
) {
  LazyColumn(
      Modifier.fillMaxSize().testTag(C.Tag.OVERVIEW_LIST),
      contentPadding =
          PaddingValues(
              start = AroundSpacing.ScreenHorizontal,
              end = AroundSpacing.ScreenHorizontal,
              top = AroundSpacing.Large,
              bottom = AroundSpacing.ExtraLarge,
          ),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    items(rows, key = { it.reservationId }) { row ->
      OverviewQuestRow(
          row,
          onClick = { onOpenQuest(row.venueId, row.questId) },
          clock = clock,
          cancelStatus = state.cancelStatusOf(row.reservationId),
          // Once the proof is sent, the quest is done on the explorer's side. Without their
          // membership, neither cancelling nor leaving is known to be safe
          onCancel =
              if (row.status.cancellable && row.leave != null) ({ onCancel(row.reservationId) })
              else null,
          offline = state.offline,
          onSendNewProof =
              if (row.status.proofReplaceable)
                  ({ onSendNewProof(row.reservationId, row.venueName) })
              else null,
          proofRetry = state.proofRetryOf(row.reservationId),
          // Only a proof that failed on the way, e.g. on a weak connection, can pass on a retry
          onRetryProof =
              if (row.proofFailure == UploadFailure.RETRYABLE) ({ onRetryProof(row.reservationId) })
              else null,
      )
    }
  }
}

/**
 * The quest flag on the tertiary colour, if there is room for it ([illustrated]), then [title] and
 * why the list is empty, as in the Figma.
 */
@Composable
private fun Empty(@StringRes title: Int, @StringRes body: Int, illustrated: Boolean) {
  val colors = MaterialTheme.colorScheme
  Column(
      Modifier.testTag(C.Tag.OVERVIEW_EMPTY),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    if (illustrated) {
      Box(
          Modifier.size(ILLUSTRATION_SIZE).background(colors.tertiary, AroundPillShape),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            painterResource(R.drawable.ic_quests),
            contentDescription = null,
            Modifier.size(ILLUSTRATION_ICON_SIZE),
            tint = colors.onTertiary,
        )
      }
    }
    Text(
        stringResource(title),
        Modifier.padding(top = AroundSpacing.ExtraSmall),
        color = colors.onBackground,
        style = AroundTextStyles.SheetTitle,
        textAlign = TextAlign.Center,
    )
    CenteredMessage(stringResource(body), Modifier.fillMaxWidth())
  }
}

/** The least room for the empty state's flag: below it, as in landscape, it would hide the text. */
private val ILLUSTRATED_MIN_HEIGHT = 250.dp
private val ILLUSTRATION_SIZE = 136.dp
private val ILLUSTRATION_ICON_SIZE = 48.dp
private val JOIN_ICON_SIZE = 18.dp

// The screen around the cards; each card has its own preview in OverviewQuestRow.kt
@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OverviewPreview() {
  AroundAppTheme {
    OverviewContent(OverviewUiState(OverviewStatus.LOADED), { _, _ -> }, {}, {}, {}, { _, _ -> })
  }
}
