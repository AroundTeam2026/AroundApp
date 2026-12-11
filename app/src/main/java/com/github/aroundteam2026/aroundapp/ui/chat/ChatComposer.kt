// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.FieldError
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/**
 * The chat's message field and send button, as in Figma's M3 · Composer, shared by both chats.
 *
 * The button is enabled only when [canSend] and [enabled], and calls [onSend].
 *
 * @param text The message being written; each edit calls [onTextChange].
 * @param enabled Whether the field takes text and the button sends; the reservation chat turns it
 *   off while offline, with a [hint] that says so.
 * @param hint What the empty field says; by default "Message".
 * @param tooLong Whether [text] is over [MAX_MESSAGE_LENGTH] characters: a line above the field
 *   then gives the limit, so a grey button doesn't look broken.
 */
@Composable
internal fun ChatComposer(
    text: String,
    onTextChange: (String) -> Unit,
    canSend: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String = stringResource(R.string.chat_message_hint),
    tooLong: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  BottomBar(colors.background, modifier) {
    if (tooLong) {
      FieldError(
          pluralStringResource(
              R.plurals.chat_message_too_long,
              MAX_MESSAGE_LENGTH,
              MAX_MESSAGE_LENGTH,
          ),
          Modifier.padding(
                  start = AroundSpacing.Large,
                  top = AroundSpacing.CompactGap,
                  end = AroundSpacing.Large,
              )
              .testTag(C.Tag.CHAT_TOO_LONG),
      )
    }
    Row(
        Modifier.padding(horizontal = AroundSpacing.Large, vertical = AroundSpacing.CompactGap),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicTextField(
          text,
          onTextChange,
          Modifier.weight(1f).semantics { contentDescription = hint }.testTag(C.Tag.CHAT_INPUT),
          enabled = enabled,
          textStyle = AroundTextStyles.Body.copy(color = colors.onSurface),
          cursorBrush = SolidColor(colors.primary),
          maxLines = FIELD_MAX_LINES,
          decorationBox = { field ->
            // At least as tall as the send button, as in Figma
            Box(
                Modifier.heightIn(min = SEND_SIZE)
                    .background(colors.surface, FIELD_SHAPE)
                    .border(FIELD_BORDER, colors.outline, FIELD_SHAPE)
                    .padding(horizontal = AroundSpacing.Large, vertical = AroundSpacing.Medium),
                contentAlignment = Alignment.CenterStart,
            ) {
              if (text.isEmpty()) {
                Text(hint, color = colors.onSurfaceVariant, style = AroundTextStyles.Body)
              }
              field()
            }
          },
      )
      IconButton(
          onSend,
          Modifier.size(SEND_SIZE).testTag(C.Tag.CHAT_SEND),
          enabled = canSend && enabled,
          colors =
              IconButtonDefaults.iconButtonColors(
                  containerColor = colors.primary,
                  contentColor = colors.onPrimary,
                  disabledContainerColor = colors.outline,
                  disabledContentColor = colors.onSurfaceVariant,
              ),
      ) {
        Icon(
            painterResource(R.drawable.ic_send),
            stringResource(R.string.chat_send),
            Modifier.size(SEND_ICON_SIZE),
        )
      }
    }
  }
}

/**
 * What replaces [ChatComposer] once the chat has closed: a padlock and "This chat has closed", as
 * tall as the composer.
 */
@Composable
internal fun ChatClosedBar(modifier: Modifier = Modifier) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  BottomBar(AroundTheme.colors.panel, modifier.testTag(C.Tag.CHAT_CLOSED)) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = BAR_HEIGHT),
        horizontalArrangement =
            Arrangement.spacedBy(AroundSpacing.Small, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = muted)
      Text(stringResource(R.string.chat_closed), color = muted, style = AroundTextStyles.Subtitle)
    }
  }
}

/** A bar at the bottom of the chat on [background], under a hairline, holding [content]. */
@Composable
private fun BottomBar(
    background: Color,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
  Column(modifier.fillMaxWidth().background(background)) {
    HorizontalDivider(thickness = BAR_BORDER, color = MaterialTheme.colorScheme.outline)
    content()
  }
}

/** The composer's height under its hairline: the send button and its padding, from Figma. */
private val BAR_HEIGHT = 64.dp

private val BAR_BORDER = 1.dp

private val FIELD_BORDER = 1.dp

private val FIELD_SHAPE = RoundedCornerShape(22.dp)

/** How many lines the field grows to before it scrolls. */
private const val FIELD_MAX_LINES = 5

/** The send button's side, which the field is at least as tall as. */
internal val SEND_SIZE = 44.dp

private val SEND_ICON_SIZE = 20.dp
