// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/**
 * The bar with the Around wordmark, as in the Figma explorer home (F3): the panel colour, rounded
 * at the bottom, over a soft shadow. A tab screen that wants it draws it at its own top, as the
 * overview does; the map runs edge to edge, so it isn't part of [BottomTabScaffold].
 */
@Composable
fun AroundHeader(modifier: Modifier = Modifier) {
  Box(
      modifier
          .fillMaxWidth()
          .shadow(
              HEADER_ELEVATION,
              AroundCorners.Header,
              ambientColor = AroundColors.HeaderShadow,
              spotColor = AroundColors.HeaderShadow,
          )
          .background(AroundTheme.colors.panel, AroundCorners.Header)
          .padding(horizontal = HORIZONTAL_PADDING, vertical = AroundSpacing.Medium)
          .height(ROW_HEIGHT)
          .testTag(C.Tag.AROUND_HEADER),
      contentAlignment = Alignment.Center,
  ) {
    AroundWordmark()
  }
}

/**
 * The Around wordmark in the accent text colour, at the size the [AroundHeader] shows it. The
 * loading screen in [AppRoot] shows it too, so the app looks the same from its first screen.
 */
@Composable
fun AroundWordmark(modifier: Modifier = Modifier) {
  Image(
      painterResource(R.drawable.around_wordmark),
      contentDescription = stringResource(R.string.app_name),
      colorFilter = ColorFilter.tint(AroundTheme.colors.accentText),
      modifier = modifier.size(WORDMARK_WIDTH, WORDMARK_HEIGHT),
  )
}

private val HEADER_ELEVATION = 8.dp
private val HORIZONTAL_PADDING = 20.dp
private val ROW_HEIGHT = 44.dp
private val WORDMARK_WIDTH = 142.dp
private val WORDMARK_HEIGHT = 34.dp
