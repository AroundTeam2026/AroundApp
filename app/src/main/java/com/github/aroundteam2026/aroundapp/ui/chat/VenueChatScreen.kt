// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.overview.rememberSlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.Clock
import java.util.Date

/** The factory of the chat of [reservationId] for the venue, on the app's repositories. */
internal fun venueChatFactory(reservationId: String) =
    ReservationChatViewModel.factory(
        reservationId,
        Role.VENUE,
        ReservationChatRepositoryProvider.repository,
    )

/**
 * The chat of one approved reservation as the venue sees it (#874), from the M3 frame "Venue chat"
 * (#644): see [VenueChatContent].
 *
 * @param onBack Closes the chat, on its back button or system back.
 * @param clock The time zone and today's date, for the slot, the days and the times shown.
 * @param offline Whether the phone is offline, which turns the message field off.
 */
@Composable
fun VenueChatScreen(
    viewModel: ReservationChatViewModel,
    onBack: () -> Unit,
    clock: Clock,
    offline: Boolean,
    modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  VenueChatContent(state, onBack, clock, modifier) {
    ReservationChatContent(
        state,
        onInputChange = viewModel::setInput,
        onSend = viewModel::send,
        onRetry = viewModel::retry,
        onSendErrorShown = viewModel::clearSendError,
        clock = clock,
        offline = offline,
    )
  }
}

/**
 * The venue's chat: the back button and the quest's title, the party's leader, size and slot under
 * it, then [chat], the chat itself: [ReservationChatContent] in the app, with the venue's own
 * messages on the right.
 *
 * The title says the quest is unavailable once loaded without one, e.g. if the quest was deleted.
 * The line under it waits for the reservation, which never comes if it isn't the venue's.
 */
@Composable
internal fun VenueChatContent(
    state: ReservationChatUiState,
    onBack: () -> Unit,
    clock: Clock,
    modifier: Modifier = Modifier,
    chat: @Composable () -> Unit,
) {
  val loaded = state.status == ChatStatus.LOADED
  Column(modifier.fillMaxSize()) {
    ChatListHeader(
        state.questTitle ?: if (loaded) stringResource(R.string.dashboard_unknown_quest) else "",
        onBack,
        C.Tag.VENUE_CHAT_BACK,
    )
    state.slotStart?.let { slotStart ->
      Text(
          contextText(state, slotStart, clock),
          Modifier.fillMaxWidth()
              .padding(horizontal = AroundSpacing.ScreenHorizontal)
              .testTag(C.Tag.VENUE_CHAT_CONTEXT),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = AroundTextStyles.Small,
          textAlign = TextAlign.Center,
      )
    }
    chat()
  }
}

/**
 * "Camille D.’s party · 3 people · Fri, Nov 6, 10:30", for the slot at [slotStart]; without the
 * size while nobody is counted in the party, as when it can't be read.
 */
@Composable
private fun contextText(state: ReservationChatUiState, slotStart: Long, clock: Clock): String {
  val formats = rememberSlotFormats(clock.zone)
  val leader = state.leaderName ?: stringResource(R.string.dashboard_unknown_explorer)
  val day = formats.day.format(Date(slotStart))
  val time = formats.time.format(Date(slotStart))
  if (state.partySize == 0)
      return stringResource(R.string.venue_chat_context_no_size, leader, day, time)
  val size = pluralStringResource(R.plurals.overview_party_size, state.partySize, state.partySize)
  return stringResource(R.string.venue_chat_context, leader, size, day, time)
}
