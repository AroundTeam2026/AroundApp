// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LoadFailed
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.overview.OneLine
import com.github.aroundteam2026.aroundapp.ui.overview.SlotFormats
import com.github.aroundteam2026.aroundapp.ui.overview.rememberSlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.Instant
import java.time.ZoneId
import java.util.Date

/**
 * The venue's Messages, as the S9 frames draw it: its open chats in one card, newest message first,
 * each with the party leader's picture and name, the quest, the newest message and when it was
 * sent.
 *
 * Without an open chat, it says when one shows up. Offline, the saved chats still show, under the
 * offline banner, which this screen places where the frames draw it, as [showOfflineBanner] says.
 *
 * @param onBack Returns to the Dashboard.
 * @param onOpenChat Opens the chat of the reservation with the given id.
 */
@Composable
fun VenueMessagesScreen(
    viewModel: VenueMessagesViewModel,
    onBack: () -> Unit,
    onOpenChat: (reservationId: String) -> Unit,
    modifier: Modifier = Modifier,
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val zone = ZoneId.systemDefault()
  VenueMessagesContent(
      state,
      onBack,
      onOpenChat,
      viewModel::retry,
      showOfflineBanner,
      zone,
      rememberSlotFormats(zone),
      modifier,
  )
}

/**
 * The stateless Messages: what [state] says, with times in [zone] written by [formats], and the
 * offline banner if [showOfflineBanner]. [onRetry] listens again after a failure.
 */
@Composable
internal fun VenueMessagesContent(
    state: VenueMessagesUiState,
    onBack: () -> Unit,
    onOpenChat: (reservationId: String) -> Unit,
    onRetry: () -> Unit,
    showOfflineBanner: Boolean,
    zone: ZoneId,
    formats: SlotFormats,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .testTag(C.Tag.VENUE_MESSAGES_SCREEN)
  ) {
    ChatListHeader(stringResource(R.string.venue_messages_title), onBack, C.Tag.VENUE_MESSAGES_BACK)
    if (showOfflineBanner) {
      OfflineBanner(Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal))
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      when {
        state.status == ChatStatus.LOADING ->
            CircularProgressIndicator(Modifier.testTag(C.Tag.VENUE_MESSAGES_LOADING))
        state.status == ChatStatus.FAILED ->
            LoadFailed(
                stringResource(R.string.my_chats_load_failed),
                onRetry,
                Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal)
                    .testTag(C.Tag.VENUE_MESSAGES_FAILED),
                retryModifier = Modifier.testTag(C.Tag.VENUE_MESSAGES_RETRY),
            )
        state.rows.isEmpty() ->
            ChatEmptyState(
                stringResource(R.string.my_chats_empty_title),
                stringResource(R.string.venue_messages_empty_body),
                C.Tag.VENUE_MESSAGES_EMPTY,
                below = null,
            )
        else ->
            ChatList(
                C.Tag.VENUE_MESSAGES_LIST,
                footer = stringResource(R.string.venue_messages_footer),
            ) {
              state.rows.forEach { row -> MessageRow(row, state.now, zone, formats, onOpenChat) }
            }
      }
    }
  }
}

/**
 * One open chat of [VenueMessagesContent]: the leader, the quest and the newest message, which was
 * sent at [VenueMessageRow.lastMessageAt], as of [now]. A tap calls [onOpenChat] with the
 * reservation's id.
 */
@Composable
private fun MessageRow(
    row: VenueMessageRow,
    now: Long,
    zone: ZoneId,
    formats: SlotFormats,
    onOpenChat: (reservationId: String) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val name = row.leaderName ?: stringResource(R.string.dashboard_unknown_explorer)
  ChatRowFrame(
      avatar = {
        ChatAvatar(
            row.leaderName,
            row.leaderPicture,
            CHAT_ROW_AVATAR_SIZE,
            AroundTextStyles.RowTitle,
        )
      },
      name = name,
      trailing = {
        Text(
            sentAtText(row.lastMessageAt, now, zone, formats),
            Modifier.testTag(C.Tag.VENUE_MESSAGES_TIME),
            color = colors.onSurfaceVariant,
            style = AroundTextStyles.Small,
        )
      },
      onClick = { onOpenChat(row.reservationId) },
      onClickLabel = stringResource(R.string.my_chats_open_chat, name),
      modifier = Modifier.testTag("${C.Tag.VENUE_MESSAGES_ROW}_${row.reservationId}"),
  ) {
    OneLine(
        row.questTitle ?: stringResource(R.string.dashboard_unknown_quest),
        C.Tag.VENUE_MESSAGES_QUEST,
        AroundTextStyles.RowSubtitle,
        colors.onSurface,
    )
    OneLine(
        if (row.lastMessageByVenue) stringResource(R.string.venue_messages_you, row.lastMessage)
        else row.lastMessage,
        C.Tag.VENUE_MESSAGES_PREVIEW,
        AroundTextStyles.Caption,
        colors.onSurfaceVariant,
    )
  }
}

/**
 * When a message sent at [sentAt] (epoch milliseconds) was sent, as of [now]: the time of day if it
 * was today, "Yesterday", or else its date. Days are those of [zone], not periods of 24 hours.
 */
@Composable
private fun sentAtText(sentAt: Long, now: Long, zone: ZoneId, formats: SlotFormats): String {
  fun dayOf(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
  return dayLabel(
      dayOf(sentAt),
      dayOf(now),
      ifToday = formats.time.format(Date(sentAt)),
      ifEarlier = formats.day.format(Date(sentAt)),
  )
}
