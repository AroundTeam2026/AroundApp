// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
    AroundButtonLabel(text)
  }
}

/**
 * Lets a button shorter than Material's 48 dp touch target keep its own minimum height in the
 * layout, as the fixed height it replaces did, instead of being padded to 48 dp. It still grows
 * when a large font wraps its label, and taps within 48 dp still reach it: Compose widens a small
 * button's touch area itself.
 */
@Composable
fun CompactButton(button: @Composable () -> Unit) {
  CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified, button)
}

/**
 * A button's label, centred, so a label that wraps at a large font stays centred in its button.
 * [AroundButton] uses it, and so does every button that keeps its own `Button`.
 *
 * @param style the label's type: a main button's by default, smaller for a pill.
 */
@Composable
fun AroundButtonLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = AroundTextStyles.Button,
) {
  Text(text, modifier, style = style, textAlign = TextAlign.Center)
}
