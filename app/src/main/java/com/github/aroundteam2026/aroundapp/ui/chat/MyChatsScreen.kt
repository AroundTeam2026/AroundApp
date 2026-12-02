// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.RoundBackButton
import com.github.aroundteam2026.aroundapp.ui.quest.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import kotlin.time.Duration.Companion.milliseconds

/**
 * "My chats" (#736), as the FF.1 frames (#720) draw it: the explorer's open chats in one card,
 * newest first, each with the other explorer's picture, name, newest message and time left. Tapping
 * one opens it. Without an open chat, it suggests finding explorers on the map.
 *
 * @param pictures Where the other explorers' pictures are downloaded from.
 * @param onBack Closes the screen, on its back button.
 * @param onOpenChat Opens the chat with the given id.
 * @param onFindExplorers Shows the explorers on the map, from the empty state.
 */
@Composable
fun MyChatsScreen(
    viewModel: MyChatsViewModel,
    pictures: UserPictureRepository,
    onBack: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onFindExplorers: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  val loader = remember(pictures) { ProfilePictures(scope, pictures) }
  LaunchedEffect(state.rows) { loader.load(state.rows.mapNotNull { it.otherPictureUrl }) }
  val loaded by loader.pictures.collectAsState()
  MyChatsContent(state, loaded, onBack, onOpenChat, onFindExplorers, viewModel::retry)
}

/**
 * The stateless "My chats": what [state] says, with the pictures [loaded] so far, by their
 * location.
 */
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
    Header(onBack)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      when {
        state.status == MyChatsStatus.LOADING ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.MY_CHATS_LOADING)
            )
        state.status == MyChatsStatus.FAILED -> Failed(onRetry, Modifier.align(Alignment.Center))
        state.rows.isEmpty() -> Empty(onFindExplorers, Modifier.align(Alignment.Center))
        else -> Chats(state, loaded, onOpenChat)
      }
    }
  }
}

/** The back button, and the title centred between it and a spacer as wide. */
@Composable
private fun Header(onBack: () -> Unit) {
  Row(
      // As the chat's own header, drawn from the same frame
      Modifier.fillMaxWidth()
          .padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    RoundBackButton(onBack, Modifier.testTag(C.Tag.MY_CHATS_BACK))
    Text(
        stringResource(R.string.my_chats_title),
        Modifier.weight(1f).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurface,
        style = AroundTextStyles.CardTitle,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.size(BACK_SIZE))
  }
}

/** The chats in one card, then the line saying how they are ordered and how long they last. */
@Composable
private fun Chats(
    state: MyChatsUiState,
    loaded: Map<String, ImageBitmap>,
    onOpenChat: (chatId: String) -> Unit,
) {
  Column(
      Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = LIST_HORIZONTAL)
          .padding(top = LIST_TOP, bottom = AroundSpacing.Large),
      verticalArrangement = Arrangement.spacedBy(FOOTER_GAP),
  ) {
    Surface(
        Modifier.fillMaxWidth()
            .shadow(CARD_ELEVATION, CARD_SHAPE, clip = false)
            .testTag(C.Tag.MY_CHATS_LIST),
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surface,
    ) {
      Column { state.rows.forEach { row -> ChatRow(row, state.now, loaded, onOpenChat) } }
    }
    Text(
        stringResource(R.string.my_chats_footer, CHAT_DURATION.inWholeHours),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Caption,
    )
  }
}

@Composable
private fun ChatRow(
    row: MyChatRow,
    now: Long,
    loaded: Map<String, ImageBitmap>,
    onOpenChat: (chatId: String) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val name = row.otherName ?: stringResource(R.string.dashboard_unknown_explorer)
  Row(
      Modifier.fillMaxWidth()
          .heightIn(min = ROW_HEIGHT)
          .clickable(
              onClickLabel = stringResource(R.string.my_chats_open_chat, name),
              role = Role.Button,
          ) {
            onOpenChat(row.chatId)
          }
          .padding(horizontal = ROW_HORIZONTAL, vertical = ROW_VERTICAL)
          .testTag("${C.Tag.MY_CHATS_ROW}_${row.chatId}"),
      horizontalArrangement = Arrangement.spacedBy(AVATAR_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    ChatAvatar(
        row.otherName,
        row.otherPictureUrl?.let { loaded[it] },
        AVATAR_SIZE,
        AroundTextStyles.RowTitle,
    )
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f),
            color = colors.onSurface,
            style = AroundTextStyles.RowTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            timeLeftText(row.closesAt, now),
            Modifier.padding(start = AroundSpacing.Small).testTag(C.Tag.MY_CHATS_TIME_LEFT),
            color = AroundTheme.colors.sage,
            style = AroundTextStyles.Badge,
        )
      }
      row.lastMessage?.let {
        Text(
            it,
            Modifier.testTag(C.Tag.MY_CHATS_PREVIEW),
            color = colors.onSurfaceVariant,
            style = AroundTextStyles.Caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/** "23 h left", or in minutes in the last hour, never "0 min left" while it is still open. */
@Composable
private fun timeLeftText(closesAt: Long, now: Long): String {
  val left = (closesAt - now).coerceAtLeast(0).milliseconds
  return if (left.inWholeHours >= 1) {
    stringResource(R.string.my_chats_hours_left, left.inWholeHours)
  } else {
    stringResource(R.string.my_chats_minutes_left, maxOf(1, left.inWholeMinutes))
  }
}

/** No open chat: what a chat is for, and a way to the explorers on the map. */
@Composable
private fun Empty(onFindExplorers: () -> Unit, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Column(
      modifier.padding(horizontal = LIST_HORIZONTAL).testTag(C.Tag.MY_CHATS_EMPTY),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(EMPTY_GAP),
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
        stringResource(R.string.my_chats_empty_title),
        Modifier.semantics { heading() },
        color = colors.onSurface,
        style = AroundTextStyles.OverlayTitle,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.my_chats_empty_body, CHAT_DURATION.inWholeHours),
        Modifier.width(EMPTY_BODY_WIDTH),
        color = colors.onSurfaceVariant,
        style = AroundTextStyles.Body,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(EMPTY_BUTTON_GAP - EMPTY_GAP))
    Button(
        onFindExplorers,
        Modifier.width(EMPTY_BUTTON_WIDTH)
            .height(EMPTY_BUTTON_HEIGHT)
            .testTag(C.Tag.MY_CHATS_FIND_EXPLORERS),
        shape = AroundPillShape,
    ) {
      Text(stringResource(R.string.my_chats_find_explorers), style = AroundTextStyles.Button)
    }
  }
}

@Composable
private fun Failed(onRetry: () -> Unit, modifier: Modifier) {
  Column(
      modifier.padding(horizontal = LIST_HORIZONTAL).testTag(C.Tag.MY_CHATS_FAILED),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    Text(
        stringResource(R.string.my_chats_load_failed),
        color = MaterialTheme.colorScheme.onSurface,
        style = AroundTextStyles.Body,
        textAlign = TextAlign.Center,
    )
    Button(onRetry, Modifier.testTag(C.Tag.MY_CHATS_RETRY), shape = AroundPillShape) {
      Text(stringResource(R.string.try_again), style = AroundTextStyles.Button)
    }
  }
}

// Sizes from the FF.1 frames (#720)
private val BACK_SIZE = 44.dp
private val LIST_HORIZONTAL = 24.dp
private val LIST_TOP = 8.dp
private val FOOTER_GAP = 16.dp
private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val CARD_ELEVATION = 6.dp
private val ROW_HEIGHT = 76.dp
private val ROW_HORIZONTAL = 16.dp
private val ROW_VERTICAL = 14.dp
private val AVATAR_SIZE = 48.dp
private val AVATAR_GAP = 14.dp
private val TEXT_GAP = 2.dp
private val EMPTY_GAP = 12.dp
private val EMPTY_ICON_CIRCLE = 72.dp
private val EMPTY_ICON_SIZE = 32.dp
private val EMPTY_BODY_WIDTH = 300.dp
private val EMPTY_BUTTON_GAP = 16.dp
private val EMPTY_BUTTON_WIDTH = 240.dp
private val EMPTY_BUTTON_HEIGHT = 52.dp
