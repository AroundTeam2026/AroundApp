// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The height of a full-screen flow's main buttons, as in the Figma frames. */
val AroundButtonHeight = 54.dp

/**
 * A full-screen flow's main action, filled and full width: "Create account" on Welcome, "Turn on
 * notifications", "Next" in the first-run pages.
 *
 * @param text the label.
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
      modifier = modifier.fillMaxWidth().height(AroundButtonHeight),
  ) {
    Text(text, style = AroundTextStyles.Button)
  }
}
