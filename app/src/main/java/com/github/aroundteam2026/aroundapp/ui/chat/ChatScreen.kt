// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.ROUND_BACK_BUTTON_SIZE
import com.github.aroundteam2026.aroundapp.ui.RoundBackButton
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.overview.SlotFormats
import com.github.aroundteam2026.aroundapp.ui.overview.rememberSlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.CompactButton
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.Date
import kotlin.time.Duration

/**
 * The chat with another explorer, as in the FF.1 frames: who it is with and how long it stays open,
 * the messages by day, "Explore quests", and the field, or "This chat has closed" once it closed.
 * In a short window, such as a phone in landscape, "Explore quests" moves into the header so the
 * messages and the field keep their room, with or without the keyboard.
 *
 * A spinner shows while it loads, and a retry if it can't be read. A failed send is said in a
 * snackbar, with its text back in the field.
 *
 * @param onBack Called by the back button.
 * @param onExploreQuests Called by "Explore quests", always shown, which opens the map.
 * @param onPartyCode Called with the code when a party code in a message is tapped.
 * @param clock The time zone and today's date, for the days and times shown.
 * @param showOfflineBanner Shows the offline banner under the header; by default, while the shell
 *   says the device is offline. Messages can still be written: they wait to send.
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onExploreQuests: () -> Unit,
    onPartyCode: (code: String) -> Unit,
    clock: Clock,
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  ChatContent(
      state,
      ChatActions(
          onBack = onBack,
          onExploreQuests = onExploreQuests,
          onPartyCode = onPartyCode,
          onInputChange = viewModel::setInput,
          onSend = viewModel::send,
          onRetry = viewModel::retry,
          onSendErrorShown = viewModel::clearSendError,
      ),
      clock,
      showOfflineBanner,
  )
}

/**
 * What the chat screen's buttons and field call.
 *
 * @property onBack Called by the back button.
 * @property onExploreQuests Called by "Explore quests".
 * @property onPartyCode Called with the code when a party code in a message is tapped.
 * @property onInputChange Called with the field's new text.
 * @property onSend Called by the send button.
 * @property onRetry Called by "Try again" after the chat failed to load.
 * @property onSendErrorShown Called once the snackbar has said a send failed.
 */
internal class ChatActions(
    val onBack: () -> Unit,
    val onExploreQuests: () -> Unit,
    val onPartyCode: (code: String) -> Unit,
    val onInputChange: (String) -> Unit,
    val onSend: () -> Unit,
    val onRetry: () -> Unit,
    val onSendErrorShown: () -> Unit,
)

/** [ChatScreen] for a given [state], so it can be shown without a view model. */
@Composable
internal fun ChatContent(
    state: ChatUiState,
    actions: ChatActions,
    clock: Clock,
    showOfflineBanner: Boolean,
) {
  val formats = rememberSlotFormats(clock.zone)
  val snackbar = remember { SnackbarHostState() }
  val sendFailed = stringResource(R.string.chat_send_failed)
  LaunchedEffect(state.sendFailed) {
    if (state.sendFailed) {
      snackbar.showSnackbar(sendFailed)
      actions.onSendErrorShown()
    }
  }
  // The window's own height, not what the keyboard leaves: portrait stays as it is, and nothing
  // moves while the keyboard slides in
  val short = LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW
  Column(
      Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .safeDrawingPadding()
          .testTag(C.Tag.CHAT_SCREEN)
  ) {
    // Weighted, so measured after the field below: in a short window, the messages give up
    // their room before the field and "Send" do
    Column(Modifier.weight(1f)) {
      Header(state, actions.onBack, onExploreQuests = actions.onExploreQuests.takeIf { short })
      if (showOfflineBanner) {
        OfflineBanner(Modifier.padding(horizontal = AroundSpacing.Large))
      }
      Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        ChatBody(state, actions, clock, formats)
      }
    }
    SnackbarHost(snackbar)
    if (!short) {
      ExploreQuests(actions.onExploreQuests)
    }
    if (state.status == ChatStatus.LOADED && state.closed) {
      ChatClosedBar()
    } else {
      ChatComposer(
          state.input,
          actions.onInputChange,
          state.canSend,
          actions.onSend,
          tooLong = state.inputTooLong,
      )
    }
  }
}

/** The spinner, the retry, the invitation to say hi, or the messages, by [state]. */
@Composable
private fun ChatBody(state: ChatUiState, actions: ChatActions, clock: Clock, formats: SlotFormats) {
  when {
    state.status == ChatStatus.LOADING ->
        CircularProgressIndicator(Modifier.testTag(C.Tag.CHAT_LOADING))
    state.status == ChatStatus.FAILED ->
        ChatLoadFailed(
            stringResource(R.string.chat_load_failed),
            C.Tag.CHAT_FAILED,
            C.Tag.CHAT_RETRY,
            actions.onRetry,
        )
    state.messages.isEmpty() && !state.closed ->
        ChatEmptyState(
            state.otherName?.let { stringResource(R.string.chat_empty_title, it) }
                ?: stringResource(R.string.chat_empty_title_no_name),
            state.closesAt?.let {
              stringResource(R.string.chat_empty_body, untilText(it, clock, formats))
            },
            C.Tag.CHAT_EMPTY,
            below = null,
        )
    else -> Messages(state, clock, formats, actions.onPartyCode)
  }
}

/**
 * The back button, then the other explorer's avatar, name, and how long the chat stays open, then a
 * small "Explore quests" calling [onExploreQuests] if given, in a short window.
 */
@Composable
private fun Header(state: ChatUiState, onBack: () -> Unit, onExploreQuests: (() -> Unit)?) {
  val colors = MaterialTheme.colorScheme
  Row(
      Modifier.fillMaxWidth()
          .padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    RoundBackButton(onBack, Modifier.testTag(C.Tag.CHAT_BACK))
    ChatAvatar(state.otherName, state.otherPicture, HEADER_AVATAR_SIZE, AroundTextStyles.FieldLabel)
    Column(Modifier.weight(1f)) {
      Text(
          state.otherName ?: stringResource(R.string.dashboard_unknown_explorer),
          Modifier.semantics { heading() },
          color = colors.onSurface,
          style = AroundTextStyles.CardTitle,
          maxLines = 1,
      )
      timeLeftText(state)?.let { (text, closed) ->
        Text(
            text,
            Modifier.testTag(C.Tag.CHAT_TIME_LEFT),
            color = if (closed) colors.error else colors.onSurfaceVariant,
            style = AroundTextStyles.Small,
        )
      }
    }
    onExploreQuests?.let { CompactExploreQuests(it) }
  }
}

/**
 * "Closes in 23 h", in minutes in the last hour, or "Closed", with whether it is closed; null until
 * the chat is read.
 */
@Composable
private fun timeLeftText(state: ChatUiState): Pair<String, Boolean>? =
    when {
      state.status != ChatStatus.LOADED -> null
      state.closed -> stringResource(R.string.chat_closed_short) to true
      else ->
          timeLeftText(
              state.timeLeft,
              R.string.chat_closes_in_hours,
              R.string.chat_closes_in_minutes,
          ) to false
    }

/**
 * An open chat's time [left]: in whole [hours] once there is at least one, else in [minutes], and
 * never "0 min" while it is still open. The chat's header and "My chats" both count so.
 */
@Composable
internal fun timeLeftText(left: Duration, @StringRes hours: Int, @StringRes minutes: Int): String =
    if (left.inWholeHours >= 1) stringResource(hours, left.inWholeHours)
    else stringResource(minutes, maxOf(1, left.inWholeMinutes))

/**
 * The messages, oldest first, under the line saying until when the two can chat, with the day above
 * each day's first message. Scrolls to the newest one when it arrives. A party code tapped in one
 * calls [onPartyCode].
 */
@Composable
private fun Messages(
    state: ChatUiState,
    clock: Clock,
    formats: SlotFormats,
    onPartyCode: (code: String) -> Unit,
) {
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
    state.closesAt?.let { closesAt ->
      item(key = WINDOW_KEY) { WindowLine(state, closesAt, clock, formats) }
    }
    messageItems(state, clock, formats, onPartyCode)
  }
}

/** Each message, after its day when it is that day's first. */
private fun LazyListScope.messageItems(
    state: ChatUiState,
    clock: Clock,
    formats: SlotFormats,
    onPartyCode: (code: String) -> Unit,
) {
  messagesByDay(state.messages, ChatMessageItem::sentAt, ChatMessageItem::id, clock, formats) {
      message ->
    ChatBubble(
        text = message.text,
        time = formats.time.format(Date(message.sentAt)),
        mine = message.mine,
        pending = message.pending,
        avatar = {
          ChatAvatar(
              state.otherName,
              state.otherPicture,
              CHAT_BUBBLE_AVATAR_SIZE,
              AroundTextStyles.Label,
          )
        },
        onPartyCode = onPartyCode,
        notSent = message.notSent,
    )
  }
}

/**
 * One item per message, in [content], after a [DayChip] when it is that day's first. [sentAt] is in
 * epoch milliseconds and [id] keys the item.
 */
internal fun <T> LazyListScope.messagesByDay(
    messages: List<T>,
    sentAt: (T) -> Long,
    id: (T) -> String,
    clock: Clock,
    formats: SlotFormats,
    content: @Composable (T) -> Unit,
) {
  var previousDay: LocalDate? = null
  for (message in messages) {
    val time = sentAt(message)
    val day = Instant.ofEpochMilli(time).atZone(clock.zone).toLocalDate()
    if (day != previousDay) {
      item(key = "day-$day") { DayChip(day, time, clock, formats) }
      previousDay = day
    }
    item(key = id(message)) { content(message) }
  }
}

/**
 * "You and Lena can chat for 24 h, until tomorrow at 14:20." while the chat is open, and "This chat
 * closed today at 14:20." once it has closed.
 */
@Composable
private fun WindowLine(state: ChatUiState, closesAt: Long, clock: Clock, formats: SlotFormats) {
  val until = untilText(closesAt, clock, formats)
  val hours = CHAT_DURATION.inWholeHours.toInt()
  Text(
      when {
        state.closed -> stringResource(R.string.chat_window_closed, until)
        state.otherName != null ->
            stringResource(R.string.chat_window, state.otherName, hours, until)
        else -> stringResource(R.string.chat_window_no_name, hours, until)
      },
      Modifier.fillMaxWidth().testTag(C.Tag.CHAT_WINDOW),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = AroundTextStyles.Small,
      textAlign = TextAlign.Center,
  )
}

/** "Today", "Yesterday" or a date such as "Mon, Nov 30", in a chip centred above the day. */
@Composable
internal fun DayChip(day: LocalDate, sentAt: Long, clock: Clock, formats: SlotFormats) {
  val label =
      dayLabel(
          day,
          LocalDate.now(clock),
          stringResource(R.string.overview_slot_today),
          formats.day.format(Date(sentAt)),
      )
  Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Text(
        label,
        Modifier.background(AroundTheme.colors.panel, AroundPillShape)
            .padding(horizontal = AroundSpacing.CompactGap, vertical = AroundSpacing.ExtraSmall)
            .testTag(C.Tag.CHAT_DAY),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Label,
    )
  }
}

/**
 * How a chat names [day], relative to [today]: [ifToday], "Yesterday", or else [ifEarlier].
 *
 * Today and earlier days differ between the chats ([DayChip] gives a date, the venue's list a time
 * or a date), so they are parameters. "Yesterday" is one string everywhere, read here, which is why
 * this is a composable.
 */
@Composable
internal fun dayLabel(day: LocalDate, today: LocalDate, ifToday: String, ifEarlier: String) =
    when (day) {
      today -> ifToday
      today.minusDays(1) -> stringResource(R.string.chat_yesterday)
      else -> ifEarlier
    }

/**
 * A chat screen with nothing to list: the chat icon on a round tile, [title], [body] if any, then
 * [below]. "Say hi to Lena" in a chat; "No open chats" in "My chats".
 */
@Composable
internal fun ChatEmptyState(
    title: String,
    body: String?,
    tag: String,
    below: (@Composable () -> Unit)?,
) {
  val colors = MaterialTheme.colorScheme
  Column(
      Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal).testTag(tag),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Box(
        Modifier.size(EMPTY_ICON_CIRCLE).background(colors.primaryContainer, AroundPillShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painterResource(R.drawable.ic_chat),
          contentDescription = null,
          Modifier.size(EMPTY_ICON_SIZE),
          tint = colors.primary,
      )
    }
    Text(
        title,
        color = colors.onBackground,
        style = AroundTextStyles.OverlayTitle,
        textAlign = TextAlign.Center,
    )
    body?.let {
      Text(
          it,
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.BodyMedium,
          textAlign = TextAlign.Center,
      )
    }
    below?.invoke()
  }
}

/** Why a chat screen couldn't load: [message], and "Try again". Shared with "My chats". */
@Composable
internal fun ChatLoadFailed(message: String, tag: String, retryTag: String, onRetry: () -> Unit) {
  Column(
      Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal).testTag(tag),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    Text(
        message,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Body,
        textAlign = TextAlign.Center,
    )
    Button(onRetry, Modifier.testTag(retryTag)) {
      Text(stringResource(R.string.try_again), style = AroundTextStyles.Button)
    }
  }
}

/** The big "Explore quests" button above the field, which sends the two to the map. */
@Composable
private fun ExploreQuests(onClick: () -> Unit) {
  Button(
      onClick,
      Modifier.fillMaxWidth()
          .padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium)
          .heightIn(min = EXPLORE_HEIGHT)
          .testTag(C.Tag.CHAT_EXPLORE_QUESTS),
      shape = AroundPillShape,
  ) {
    ExploreQuestsLabel(EXPLORE_ICON_SIZE, AroundTextStyles.Button)
  }
}

/** "Explore quests" at the end of the header in a short window, as tall as the back button. */
@Composable
private fun CompactExploreQuests(onClick: () -> Unit) {
  // 44 dp like the back button, rather than Material's 48 dp touch target, until its label wraps
  CompactButton {
    Button(
        onClick,
        Modifier.heightIn(min = ROUND_BACK_BUTTON_SIZE).testTag(C.Tag.CHAT_EXPLORE_QUESTS),
        shape = AroundPillShape,
        contentPadding = PaddingValues(horizontal = AroundSpacing.Large),
    ) {
      ExploreQuestsLabel(COMPACT_EXPLORE_ICON_SIZE, AroundTextStyles.FieldLabel)
    }
  }
}

/** The pin, [iconSize] wide, then "Explore quests" in [style]. */
@Composable
private fun ExploreQuestsLabel(iconSize: Dp, style: TextStyle) {
  Icon(
      painterResource(R.drawable.ic_address_pin),
      contentDescription = null,
      Modifier.size(iconSize),
  )
  Text(
      stringResource(R.string.chat_explore_quests),
      Modifier.padding(start = AroundSpacing.Small),
      style = style,
  )
}

/**
 * "today at 14:20", "tomorrow at 14:20", "yesterday at 14:20" for a chat that closed yesterday, or
 * "Wed, Dec 2 at 14:20" further away.
 */
@Composable
private fun untilText(closesAt: Long, clock: Clock, formats: SlotFormats): String {
  val time = formats.time.format(Date(closesAt))
  val today = LocalDate.now(clock)
  return when (Instant.ofEpochMilli(closesAt).atZone(clock.zone).toLocalDate()) {
    today -> stringResource(R.string.chat_until_today, time)
    today.plusDays(1) -> stringResource(R.string.chat_until_tomorrow, time)
    today.minusDays(1) -> stringResource(R.string.chat_until_yesterday, time)
    else -> stringResource(R.string.chat_until_date, formats.day.format(Date(closesAt)), time)
  }
}

private const val WINDOW_KEY = "window"
private val HEADER_AVATAR_SIZE = 40.dp
private val EMPTY_ICON_CIRCLE = 72.dp
private val EMPTY_ICON_SIZE = 32.dp
private val EXPLORE_HEIGHT = 52.dp
private val EXPLORE_ICON_SIZE = 24.dp
private val COMPACT_EXPLORE_ICON_SIZE = 20.dp

/**
 * Below this window height, as on a phone in landscape, "Explore quests" moves into the header:
 * with the keyboard open, the messages would otherwise get a thin strip, or none. It is Material's
 * compact height: phones in landscape are under it, phones in portrait and tablets are over it.
 */
private val SHORT_WINDOW = 480.dp
