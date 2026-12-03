// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The height of a screen's main button in the Figma frames: the main action of a full-screen step
 * or a form. [AroundButton], and the main buttons that keep their own `Button` (outlined, side by
 * side or with a spinner), take it as a minimum, so a label that needs a second line grows the
 * button instead of being cut off.
 */
val AroundButtonHeight = 54.dp

/**
 * A screen's main action, filled and full width, such as the button that continues a form or a
 * flow.
 *
 * @param text the label.
 * @param enabled false greys the button out and ignores taps, e.g. while saving.
 */
@Composable
fun AroundButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  Button(
      onClick = onClick,
      enabled = enabled,
      shape = MaterialTheme.shapes.medium,
      modifier = modifier.fillMaxWidth().heightIn(min = AroundButtonHeight),
  ) {
    Text(text, style = AroundTextStyles.Button, textAlign = TextAlign.Center)
  }
}
