// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.ui.ROUND_BACK_BUTTON_SIZE
import com.github.aroundteam2026.aroundapp.ui.RoundBackButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

// The pieces "My chats" (#736) and the venue's Messages (#873) share, as the FF.1 frames (#720) and
// the S9 frames (#865) draw them alike.

/**
 * The back button, tagged [backTag], and [title] centred between it and a spacer as wide.
 * [modifier] is applied to the whole header.
 */
@Composable
internal fun ChatListHeader(
    title: String,
    onBack: () -> Unit,
    backTag: String,
    modifier: Modifier = Modifier,
) {
  Row(
      // As the chat's own header, drawn from the same frame
      modifier
          .fillMaxWidth()
          .padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    RoundBackButton(onBack, Modifier.testTag(backTag))
    Text(
        title,
        Modifier.weight(1f).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurface,
        style = AroundTextStyles.CardTitle,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.size(ROUND_BACK_BUTTON_SIZE))
  }
}

/**
 * The chats' rows in one card, then the [footer] line saying how they are ordered, if there is one.
 * The card's tag is [listTag]; its rows are [ChatRowFrame]s. [modifier] is applied to the scrolling
 * column that holds the card and the footer.
 */
@Composable
internal fun ChatList(
    listTag: String,
    modifier: Modifier = Modifier,
    footer: String? = null,
    rows: @Composable ColumnScope.() -> Unit,
) {
  Column(
      modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = AroundSpacing.ScreenHorizontal)
          .padding(top = AroundSpacing.Small, bottom = AroundSpacing.Large),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    Surface(
        Modifier.fillMaxWidth()
            .shadow(CARD_ELEVATION, MaterialTheme.shapes.large, clip = false)
            .testTag(listTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
    ) {
      Column(content = rows)
    }
    if (footer != null) {
      Text(
          footer,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = AroundTextStyles.Caption,
      )
    }
  }
}

/**
 * One chat in a [ChatList]: the [avatar], then [name] with [trailing] at its right end, then the
 * [details] lines under them. A tap calls [onClick], which screen readers announce as
 * [onClickLabel].
 */
@Composable
internal fun ChatRowFrame(
    avatar: @Composable () -> Unit,
    name: String,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
    onClickLabel: String,
    modifier: Modifier = Modifier,
    details: @Composable ColumnScope.() -> Unit,
) {
  Row(
      modifier
          .fillMaxWidth()
          .heightIn(min = ROW_MIN_HEIGHT)
          .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
          .padding(horizontal = AroundSpacing.Large, vertical = AroundSpacing.InsetPadding),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.InsetPadding),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    avatar()
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ROW_TEXT_GAP)) {
      Row(
          horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            name,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
            style = AroundTextStyles.RowTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
      }
      details()
    }
  }
}

/** The size of a chat row's avatar, from the frames. */
internal val CHAT_ROW_AVATAR_SIZE = 48.dp

private val CARD_ELEVATION = 6.dp
private val ROW_MIN_HEIGHT = 76.dp
private val ROW_TEXT_GAP = 2.dp
