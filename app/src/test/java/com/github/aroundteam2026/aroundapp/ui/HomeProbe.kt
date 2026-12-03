// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * Stands in for the home a gate opens, so a gate test can tell whether home started, and how many
 * times: the map asks for location when it does.
 */
class HomeProbe {
  /** How many times home started. */
  var starts = 0
    private set

  /** The home itself: a [TEXT] the test can find. */
  @Composable
  fun Content() {
    DisposableEffect(Unit) {
      starts++
      onDispose {}
    }
    Text(TEXT)
  }

  companion object {
    const val TEXT = "Home"
  }
}
