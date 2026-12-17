// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * A centered spinner, or [content] in its place, filling the screen, on the theme's background.
 *
 * Every screen shown while something is read uses this one, so none can forget the background:
 * bare, the window's showed through and flashed white (#1043).
 *
 * @param modifier Applies to the screen; give it the test tag of the screen that shows it.
 * @param content What the screen shows in its centre; the app's own loading shows its wordmark.
 */
@Composable
fun LoadingScreen(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = { CircularProgressIndicator() },
) {
  Box(
      modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
      contentAlignment = Alignment.Center,
  ) {
    content()
  }
}
