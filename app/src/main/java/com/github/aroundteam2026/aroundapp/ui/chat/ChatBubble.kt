// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.ProfilePhoto
import com.github.aroundteam2026.aroundapp.ui.quest.initialsOf
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/**
 * One chat message, as in Figma's M3 · Message. The user's own [mine] messages sit on the right in
 * a purple bubble; the other person's sit on the left in a panel bubble, after their [avatar].
 *
 * Under the bubble is [time], or "Waiting to send" while the message is [pending], with the bubble
 * faded. Built on its own so the party and venue chat (E42) can reuse it.
 *
 * @param time When it was sent, already formatted for the phone's locale and clock setting.
 * @param avatar The sender's avatar, shown before the other person's messages only.
 * @param sender Who wrote it, above the bubble, when the chat has several senders (E42); none by
 *   default.
 * @param fromVenue Whether the venue wrote it, which tints the bubble lilac as in Figma.
 */
@Composable
internal fun ChatBubble(
    text: String,
    time: String,
    mine: Boolean,
    pending: Boolean,
    avatar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    sender: (@Composable () -> Unit)? = null,
    fromVenue: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  Row(
      modifier.fillMaxWidth(),
      horizontalArrangement =
          if (mine) Arrangement.End else Arrangement.spacedBy(AroundSpacing.Small),
      verticalAlignment = Alignment.Bottom,
  ) {
    if (!mine) avatar()
    Column(
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
    ) {
      if (!mine) sender?.invoke()
      Text(
          text,
          // Faded first, so the bubble fades with its text
          Modifier.alpha(if (pending) PENDING_ALPHA else 1f)
              .clip(if (mine) MINE_SHAPE else THEIRS_SHAPE)
              .background(
                  when {
                    mine -> colors.primary
                    fromVenue -> AroundTheme.colors.lavender
                    else -> AroundTheme.colors.panel
                  }
              )
              .padding(horizontal = AroundSpacing.InsetPadding, vertical = AroundSpacing.CompactGap)
              .widthIn(max = TEXT_MAX_WIDTH)
              .testTag(C.Tag.CHAT_BUBBLE),
          color = if (mine) colors.onPrimary else colors.onSurface,
          style = AroundTextStyles.ChatMessage,
      )
      Text(
          if (pending) stringResource(R.string.waiting_to_send) else time,
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Timestamp,
      )
    }
  }
}

/**
 * A person's [picture], or else the initials of their [name], on a purple circle of [size]. Without
 * either it shows "?".
 *
 * @param initialsStyle The initials' text style, which grows with [size].
 * @param color The circle's colour: purple, as in the explorers' chat, unless the chat's frames say
 *   otherwise (the party and venue chat's are teal).
 */
@Composable
internal fun ChatAvatar(
    name: String?,
    picture: ImageBitmap?,
    size: Dp,
    initialsStyle: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = AroundColors.DarkPurple,
) {
  Box(
      modifier.size(size).clip(AroundPillShape).background(color).clearAndSetSemantics {
        testTag = if (picture != null) C.Tag.CHAT_AVATAR_PICTURE else C.Tag.CHAT_AVATAR_INITIALS
      },
      contentAlignment = Alignment.Center,
  ) {
    if (picture != null) {
      ProfilePhoto(picture, Modifier.fillMaxSize())
    } else {
      Text(
          name?.let(::initialsOf) ?: stringResource(R.string.dashboard_unknown_initials),
          color = AroundColors.Paper,
          style = initialsStyle,
          maxLines = 1,
      )
    }
  }
}

/** The size of the avatar beside the other person's messages. */
internal val CHAT_BUBBLE_AVATAR_SIZE = 28.dp

/** The widest a message's text gets before it wraps, from Figma. */
private val TEXT_MAX_WIDTH = 240.dp

/** How faded a message waiting to send is. */
private const val PENDING_ALPHA = 0.6f

private val BUBBLE_CORNER = 18.dp

/** The tighter corner that points at the sender: bottom right for mine, bottom left for theirs. */
private val TAIL_CORNER = 6.dp

private val MINE_SHAPE =
    RoundedCornerShape(
        topStart = BUBBLE_CORNER,
        topEnd = BUBBLE_CORNER,
        bottomEnd = TAIL_CORNER,
        bottomStart = BUBBLE_CORNER,
    )

private val THEIRS_SHAPE =
    RoundedCornerShape(
        topStart = BUBBLE_CORNER,
        topEnd = BUBBLE_CORNER,
        bottomEnd = BUBBLE_CORNER,
        bottomStart = TAIL_CORNER,
    )
