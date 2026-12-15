// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/**
 * A line of error text in the error colour, announced when it changes: under a field, or for a
 * whole form or screen.
 */
@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) {
  Text(
      text,
      style = AroundTextStyles.Caption,
      color = MaterialTheme.colorScheme.error,
      modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
  )
}
