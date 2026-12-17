// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonHeight
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonLabel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.DISABLED_ALPHA
import com.github.aroundteam2026.aroundapp.ui.tutorial.testTagAndTarget

/**
 * The outlined half of a pair of buttons, as Figma's `Button/Secondary`: a purple ring and label,
 * faded while disabled. It fills its row's height, so in a row as tall as its taller button the
 * pair stays even when one label wraps.
 */
@Composable
internal fun RowScope.SecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
) {
  val primary = MaterialTheme.colorScheme.primary
  val accent = AroundTheme.colors.accentText
  OutlinedButton(
      onClick = onClick,
      enabled = enabled,
      modifier =
          Modifier.weight(1f).fillMaxHeight().heightIn(min = AroundButtonHeight).testTag(tag),
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(BUTTON_BORDER_WIDTH, if (enabled) primary else primary.disabled()),
      colors =
          ButtonDefaults.outlinedButtonColors(
              contentColor = accent,
              disabledContentColor = accent.disabled(),
          ),
  ) {
    AroundButtonLabel(text)
  }
}

/**
 * The filled half of a pair of buttons, as Figma's `Button/Primary`, faded while disabled. While
 * [busy], a spinner comes before [text]. It fills its row's height, like [SecondaryButton].
 */
@Composable
internal fun RowScope.PrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
    busy: Boolean = false,
) {
  Button(
      onClick = onClick,
      enabled = enabled,
      modifier =
          Modifier.weight(1f)
              .fillMaxHeight()
              .heightIn(min = AroundButtonHeight)
              .testTagAndTarget(tag),
      shape = MaterialTheme.shapes.medium,
      colors =
          ButtonDefaults.buttonColors(
              disabledContainerColor = MaterialTheme.colorScheme.primary.disabled(),
              disabledContentColor = MaterialTheme.colorScheme.onPrimary.disabled(),
          ),
  ) {
    if (busy) {
      CircularProgressIndicator(
          Modifier.size(PROGRESS_SIZE),
          color = LocalContentColor.current,
          strokeWidth = PROGRESS_STROKE,
      )
      Spacer(Modifier.width(AroundSpacing.Small))
    }
    AroundButtonLabel(text)
  }
}

private fun Color.disabled() = copy(alpha = DISABLED_ALPHA)

private val BUTTON_BORDER_WIDTH = 1.5.dp
private val PROGRESS_SIZE = 20.dp
private val PROGRESS_STROKE = 2.dp
