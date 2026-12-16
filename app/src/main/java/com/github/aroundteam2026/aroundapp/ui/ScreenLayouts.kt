// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing

/**
 * A full-screen step on the theme's background, such as the notification explanation or the
 * first-run pages: a column inside the screen's safe area, with the screen's side and bottom
 * margins.
 *
 * @param top the space above the content, which differs per screen.
 * @param scrolls lets the column scroll when its content is taller than the screen, as in landscape
 *   or with a large font, through [FullHeightScrollColumn]. Off for a screen whose middle scrolls
 *   on its own, like the first-run pages' pager, which needs a fixed height to share.
 */
@Composable
fun FullScreenColumn(
    top: Dp,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    scrolls: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
  Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    val padding = screenPadding(top)
    if (scrolls) {
      FullHeightScrollColumn(
          Modifier.safeDrawingPadding(),
          contentPadding = padding,
          horizontalAlignment = horizontalAlignment,
      ) {
        content()
      }
    } else {
      Column(
          Modifier.safeDrawingPadding().padding(padding),
          horizontalAlignment = horizontalAlignment,
          content = content,
      )
    }
  }
}

/**
 * A full-screen step's padding: the screen's side and bottom margins, and [top], which differs per
 * screen.
 */
fun screenPadding(top: Dp) =
    PaddingValues(
        start = AroundSpacing.ScreenHorizontal,
        end = AroundSpacing.ScreenHorizontal,
        top = top,
        bottom = AroundSpacing.ScreenBottom,
    )

/**
 * A column at least as tall as the space it's given, so its content can be centred or spread with
 * weights, that scrolls when the content is taller, as in landscape or with a large font.
 *
 * @param contentPadding the space around the content, inside the scrolling area.
 * @param horizontalAlignment where content narrower than the column goes. Unlike [Column] and
 *   [FullScreenColumn], it centres by default, for a hero layout; a form passes [Alignment.Start].
 * @param content gets `maxHeight`, the height it has inside [contentPadding] before the column
 *   scrolls, so it can leave out what doesn't fit, as the first-run pages do with their icon.
 */
@Composable
fun FullHeightScrollColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.(maxHeight: Dp) -> Unit,
) {
  BoxWithConstraints(modifier) {
    val contentHeight =
        maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding()
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
    ) {
      content(contentHeight)
    }
  }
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
