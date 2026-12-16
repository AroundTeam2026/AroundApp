// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LoadFailed
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.overview.rememberSlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.Clock
import java.util.Date

/**
 * The chat of the approved reservation [reservationId], shown in the quest details. Its ViewModel
 * is kept per reservation, so showing another reservation never reuses it.
 *
 * @param factory Builds the ViewModel: [explorerChatFactory] in the app, a fake one in tests.
 */
@Composable
fun ReservationChatRoute(reservationId: String, factory: ViewModelProvider.Factory) =
    ReservationChat(viewModel(key = reservationId, factory = factory))

/**
 * The factory of the chat of [reservationId] for the explorer in its party, on the app's
 * repositories.
 */
internal fun explorerChatFactory(container: AppContainer, reservationId: String) =
    ReservationChatViewModel.factory(container, reservationId, Role.EXPLORER)

/**
 * The reservation chat of [viewModel], shown in the quest details: see [ReservationChatContent].
 *
 * @param clock The time zone and today's date, for the days and times shown.
 * @param offline Whether the phone is offline; by default, while the shell says so.
 */
@Composable
fun ReservationChat(
    viewModel: ReservationChatViewModel,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
    offline: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  ReservationChatContent(
      state,
      onInputChange = viewModel::setInput,
      onSend = viewModel::send,
      onRetry = viewModel::retry,
      onSendErrorShown = viewModel::clearSendError,
      clock = clock,
      offline = offline,
      modifier = modifier,
  )
}

/**
 * The chat between the explorer's party and the venue, as in the M3 messaging frames: the messages
 * by day, each other sender named above theirs and the venue's tagged "Venue" on a lilac bubble,
 * then the field, or "This chat has closed". Without messages it invites the party to say hi to the
 * venue or, when [ReservationChatUiState.forVenue], the venue to say hi to the party.
 *
 * A spinner shows while it loads, and a retry if it can't be read. A failed send is said in a
 * snackbar, with its text back in the field.
 *
 * It makes room for the keyboard itself, so the field and "Send" stay above it: the app resizes for
 * the keyboard rather than sliding the whole screen up.
 *
 * @param offline Whether the phone is offline: the messages stay readable, but the field is off and
 *   says "You're offline", as sending needs a connection.
 * @param clock The time zone and today's date, for the days and times shown.
 */
@Composable
internal fun ReservationChatContent(
    state: ReservationChatUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit,
    onSendErrorShown: () -> Unit,
    clock: Clock,
    offline: Boolean,
    modifier: Modifier = Modifier,
) {
  val snackbar = remember { SnackbarHostState() }
  val sendFailed = stringResource(R.string.chat_send_failed)
  LaunchedEffect(state.sendFailed) {
    if (state.sendFailed) {
      snackbar.showSnackbar(sendFailed)
      onSendErrorShown()
    }
  }
  val venueName = state.venueName ?: stringResource(R.string.reservation_chat_unknown_venue)
  Column(modifier.fillMaxSize().imePadding()) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      when {
        state.status == ChatStatus.LOADING ->
            CircularProgressIndicator(Modifier.testTag(C.Tag.CHAT_LOADING))
        state.status == ChatStatus.FAILED ->
            LoadFailed(
                stringResource(R.string.chat_load_failed),
                onRetry,
                Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal)
                    .testTag(C.Tag.CHAT_FAILED),
                retryModifier = Modifier.testTag(C.Tag.CHAT_RETRY),
            )
        state.messages.isEmpty() && !state.closed ->
            ChatEmptyState(
                if (state.forVenue) stringResource(R.string.venue_chat_empty_title)
                else stringResource(R.string.reservation_chat_empty_title, venueName),
                if (state.forVenue) stringResource(R.string.venue_chat_empty_body)
                else stringResource(R.string.reservation_chat_empty_body),
                C.Tag.CHAT_EMPTY,
                below = null,
            )
        else -> ReservationMessages(state, venueName, clock)
      }
    }
    SnackbarHost(snackbar)
    if (state.status == ChatStatus.LOADED && state.closed) {
      ChatClosedBar()
    } else {
      ChatComposer(
          state.input,
          onInputChange,
          state.canSend && !offline,
          onSend,
          enabled = !offline,
          hint =
              if (offline) stringResource(R.string.offline_hint_title)
              else stringResource(R.string.chat_message_hint),
          tooLong = state.inputTooLong,
      )
    }
  }
}

/**
 * The messages, oldest first, under the line saying the venue approved, worded for the venue when
 * it is the one reading, with the day above each day's first message. Once the chat has closed, the
 * line only says it is read-only, without the approval or a time: the reservation may have been
 * cancelled, which closes its chat before [ReservationChatUiState.closesAt] (#1069). Scrolls to the
 * newest message when it arrives.
 */
@Composable
private fun ReservationMessages(state: ReservationChatUiState, venueName: String, clock: Clock) {
  val formats = rememberSlotFormats(clock.zone)
  val list = rememberLazyListState()
  val newest = state.messages.lastOrNull()?.id
  LaunchedEffect(newest) {
    if (newest != null) list.scrollToItem(list.layoutInfo.totalItemsCount - 1)
  }
  LazyColumn(
      Modifier.fillMaxSize().testTag(C.Tag.CHAT_MESSAGES),
      state = list,
      contentPadding =
          PaddingValues(
              horizontal = AroundSpacing.ScreenHorizontal,
              vertical = AroundSpacing.Large,
          ),
      // Few messages sit at the bottom, by the field, as in Figma
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large, Alignment.Bottom),
  ) {
    item(key = APPROVED_KEY) {
      Text(
          when {
            state.closed -> stringResource(R.string.reservation_chat_read_only)
            state.forVenue -> stringResource(R.string.venue_chat_approved)
            else -> stringResource(R.string.reservation_chat_approved, venueName)
          },
          Modifier.fillMaxWidth().testTag(C.Tag.RESERVATION_CHAT_APPROVED),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = AroundTextStyles.Small,
          textAlign = TextAlign.Center,
      )
    }
    messagesByDay(
        state.messages,
        ReservationChatMessageItem::sentAt,
        ReservationChatMessageItem::id,
        clock,
        formats,
    ) { message ->
      ChatBubble(
          text = message.text,
          time = formats.time.format(Date(message.sentAt)),
          mine = message.mine,
          pending = message.pending,
          avatar = {
            ChatAvatar(
                message.senderName,
                message.senderPicture,
                CHAT_BUBBLE_AVATAR_SIZE,
                AroundTextStyles.Label,
                color = MaterialTheme.colorScheme.secondary,
            )
          },
          sender = { Sender(message, venueName) },
          fromVenue = message.fromVenue,
          notSent = message.notSent,
      )
    }
  }
}

/** The sender's name above a message, with the "Venue" tag after the venue's. */
@Composable
private fun Sender(message: ReservationChatMessageItem, venueName: String) {
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        message.senderName
            ?: if (message.fromVenue) venueName
            else stringResource(R.string.dashboard_unknown_explorer),
        color = MaterialTheme.colorScheme.onSurface,
        style = AroundTextStyles.Label,
        maxLines = 1,
    )
    if (message.fromVenue) {
      Text(
          stringResource(R.string.reservation_chat_venue_tag),
          Modifier.background(MaterialTheme.colorScheme.secondary, AroundCorners.Tag)
              .padding(horizontal = AroundSpacing.Small, vertical = AroundSpacing.Hairline),
          color = MaterialTheme.colorScheme.onSecondary,
          style = AroundTextStyles.Label,
      )
    }
  }
}

private const val APPROVED_KEY = "approved"
