// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/**
 * A screen's failed load: [message], saying what couldn't be loaded, over "Try again". Every screen
 * that loads its content shows it the same way (#1103).
 *
 * @param message What couldn't be loaded, e.g. "Couldn't load your quests."
 * @param onRetry Called when the user taps "Try again".
 * @param modifier Applies to the column, e.g. for the screen's test tag on the whole state.
 * @param messageModifier Applies to the message, e.g. for the screen's test tag on its text.
 * @param retryModifier Applies to "Try again", e.g. for the screen's test tag on the button.
 */
@Composable
fun LoadFailed(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    messageModifier: Modifier = Modifier,
    retryModifier: Modifier = Modifier,
) {
  Column(
      modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    CenteredMessage(message, messageModifier)
    Button(onRetry, retryModifier) {
      Text(stringResource(R.string.try_again), style = AroundTextStyles.Button)
    }
  }
}

/**
 * A short centred line of muted text, as a screen's failed and empty states write it.
 *
 * @param text What to say.
 * @param modifier Places the text, e.g. with the screen's test tag.
 */
@Composable
fun CenteredMessage(text: String, modifier: Modifier = Modifier) {
  Text(
      text,
      modifier,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = AroundTextStyles.Description,
      textAlign = TextAlign.Center,
  )
}

/**
 * Fills the space it is given, inside the screen's side margins, and centres [content] in it, as a
 * screen does with its loading, failed and empty states.
 *
 * @param modifier Applies to the box.
 * @param content What to centre.
 */
@Composable
fun CenteredInScreen(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Box(
      modifier.fillMaxSize().padding(horizontal = AroundSpacing.ScreenHorizontal),
      contentAlignment = Alignment.Center,
  ) {
    content()
  }
}
