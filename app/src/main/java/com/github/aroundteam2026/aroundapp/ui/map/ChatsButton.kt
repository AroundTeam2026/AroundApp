// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/**
 * What the map's chat button needs (#736): how many chats the explorer has open, shown on its
 * badge, and what tapping it does, which opens "My chats".
 */
class MapChats(val openCount: Int, val onOpen: () -> Unit)

/**
 * The round chat button on the map, as the FF.1 frames (#720) draw it next to Locate, with a badge
 * counting the open chats. Without an open chat, the badge is hidden and the button stays, so "My
 * chats" can still be found.
 */
@Composable
internal fun ChatsButton(chats: MapChats, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val label =
      if (chats.openCount > 0) {
        stringResource(R.string.my_chats_open) +
            ", " +
            pluralStringResource(R.plurals.my_chats_open_count, chats.openCount, chats.openCount)
      } else {
        stringResource(R.string.my_chats_open)
      }
  Box(modifier) {
    Surface(
        onClick = chats.onOpen,
        modifier =
            Modifier.size(BUTTON_SIZE).testTag(C.Tag.MAP_CHATS_BUTTON).semantics {
              contentDescription = label
            },
        shape = CircleShape,
        color = colors.surface,
        contentColor = colors.onSurface,
        shadowElevation = BUTTON_ELEVATION,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_chat), null, Modifier.size(ICON_SIZE))
      }
    }
    if (chats.openCount > 0) {
      Surface(
          Modifier.align(Alignment.TopEnd)
              .offset(x = BADGE_OUTSIDE, y = -BADGE_OUTSIDE)
              .defaultMinSize(minWidth = BADGE_SIZE, minHeight = BADGE_SIZE)
              // The button's description already says the count, so TalkBack reads it once
              .clearAndSetSemantics { testTag = C.Tag.MAP_CHATS_BADGE },
          shape = CircleShape,
          color = colors.primary,
          contentColor = colors.onPrimary,
          // The outline is the button's own surface, so the badge reads as cut out of it
          border = BorderStroke(BADGE_OUTLINE, colors.surface),
      ) {
        Text(
            badgeText(chats.openCount),
            Modifier.padding(horizontal = BADGE_PADDING),
            style = AroundTextStyles.Badge,
            textAlign = TextAlign.Center,
        )
      }
    }
  }
}

/** What the badge shows for [openCount] open chats: the count, or "9+" past nine. */
internal fun badgeText(openCount: Int): String =
    if (openCount > MAX_SHOWN) "$MAX_SHOWN+" else openCount.toString()

// Sizes from the FF.1 frames (#720)
private val BUTTON_SIZE = 48.dp
private val ICON_SIZE = 22.dp
private val BUTTON_ELEVATION = 4.dp
private val BADGE_SIZE = 18.dp
private val BADGE_OUTSIDE = 4.dp
private val BADGE_OUTLINE = 2.dp
private val BADGE_PADDING = 5.dp

/** The most the badge counts; past it, it reads "9+". */
private const val MAX_SHOWN = 9
