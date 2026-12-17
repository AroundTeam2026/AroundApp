// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/**
 * The Around wordmark in the accent text colour, read out as the app's name. The header, the app's
 * loading screen and Welcome all draw this one, so its tint and description can't drift apart.
 *
 * @param modifier Applies to the wordmark.
 * @param width How wide it is drawn; its height follows the image. Defaults to the header's.
 */
@Composable
fun AroundWordmark(modifier: Modifier = Modifier, width: Dp = HEADER_WORDMARK_WIDTH) {
  Image(
      painterResource(R.drawable.around_wordmark),
      contentDescription = stringResource(R.string.app_name),
      colorFilter = ColorFilter.tint(AroundTheme.colors.accentText),
      modifier = modifier.width(width),
  )
}

private val HEADER_WORDMARK_WIDTH = 142.dp
