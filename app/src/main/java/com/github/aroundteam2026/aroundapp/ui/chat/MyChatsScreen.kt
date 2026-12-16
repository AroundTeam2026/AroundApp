// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LoadFailed
import com.github.aroundteam2026.aroundapp.ui.overview.OneLine
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import kotlin.time.Duration.Companion.milliseconds

/**
 * "My chats", as the FF.1 frames draw it: the explorer's open chats in one card, newest first, each
 * with the other explorer's picture (from the [viewModel]'s pictures), name, newest message and
 * time left. Without an open chat, it suggests finding explorers on the map.
 */
@Composable
fun MyChatsScreen(
    viewModel: MyChatsViewModel,
    onBack: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onFindExplorers: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val loaded by viewModel.pictures.collectAsStateWithLifecycle()
  MyChatsContent(state, loaded, onBack, onOpenChat, onFindExplorers, viewModel::retry)
}

/** The stateless "My chats": what [state] says, with the pictures [loaded] so far, by location. */
@Composable
internal fun MyChatsContent(
    state: MyChatsUiState,
    loaded: Map<String, ImageBitmap>,
    onBack: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onFindExplorers: () -> Unit,
    onRetry: () -> Unit,
) {
  Column(
      Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .testTag(C.Tag.MY_CHATS_SCREEN)
  ) {
    ChatListHeader(stringResource(R.string.my_chats_title), onBack, C.Tag.MY_CHATS_BACK)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      when {
        state.status == MyChatsStatus.LOADING ->
            CircularProgressIndicator(Modifier.testTag(C.Tag.MY_CHATS_LOADING))
        state.status == MyChatsStatus.FAILED ->
            LoadFailed(
                stringResource(R.string.my_chats_load_failed),
                onRetry,
                Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal)
                    .testTag(C.Tag.MY_CHATS_FAILED),
                retryModifier = Modifier.testTag(C.Tag.MY_CHATS_RETRY),
            )
        state.rows.isEmpty() -> Empty(onFindExplorers)
        else -> Chats(state, loaded, onOpenChat)
      }
    }
  }
}

/** The chats in one card, newest first. Each row says how long it has left, so no footer. */
@Composable
private fun Chats(
    state: MyChatsUiState,
    loaded: Map<String, ImageBitmap>,
    onOpenChat: (chatId: String) -> Unit,
) {
  ChatList(C.Tag.MY_CHATS_LIST) {
    state.rows.forEach { row -> ChatRow(row, state.now, loaded, onOpenChat) }
  }
}

@Composable
private fun ChatRow(
    row: MyChatRow,
    now: Long,
    loaded: Map<String, ImageBitmap>,
    onOpenChat: (chatId: String) -> Unit,
) {
  val name = row.otherName ?: stringResource(R.string.dashboard_unknown_explorer)
  ChatRowFrame(
      avatar = {
        ChatAvatar(
            row.otherName,
            row.otherPictureUrl?.let { loaded[it] },
            CHAT_ROW_AVATAR_SIZE,
            AroundTextStyles.RowTitle,
        )
      },
      name = name,
      trailing = {
        Text(
            timeLeftText(
                (row.closesAt - now).coerceAtLeast(0).milliseconds,
                R.string.my_chats_hours_left,
                R.string.my_chats_minutes_left,
            ),
            Modifier.testTag(C.Tag.MY_CHATS_TIME_LEFT),
            color = AroundTheme.colors.sage,
            style = AroundTextStyles.Badge,
        )
      },
      onClick = { onOpenChat(row.chatId) },
      onClickLabel = stringResource(R.string.my_chats_open_chat, name),
      modifier = Modifier.testTag("${C.Tag.MY_CHATS_ROW}_${row.chatId}"),
  ) {
    row.lastMessage?.let {
      OneLine(
          it,
          C.Tag.MY_CHATS_PREVIEW,
          AroundTextStyles.Caption,
          MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** No open chat: what a chat is for, and a way to the explorers on the map. */
@Composable
private fun Empty(onFindExplorers: () -> Unit) =
    ChatEmptyState(
        stringResource(R.string.my_chats_empty_title),
        stringResource(R.string.my_chats_empty_body, CHAT_DURATION.inWholeHours),
        C.Tag.MY_CHATS_EMPTY,
        below = {
          Button(
              onFindExplorers,
              Modifier.width(EMPTY_BUTTON_WIDTH)
                  .height(EMPTY_BUTTON_HEIGHT)
                  .testTag(C.Tag.MY_CHATS_FIND_EXPLORERS),
              shape = AroundPillShape,
          ) {
            Text(stringResource(R.string.my_chats_find_explorers), style = AroundTextStyles.Button)
          }
        },
    )

// Sizes from the FF.1 frames
private val EMPTY_BUTTON_WIDTH = 240.dp
private val EMPTY_BUTTON_HEIGHT = 52.dp
