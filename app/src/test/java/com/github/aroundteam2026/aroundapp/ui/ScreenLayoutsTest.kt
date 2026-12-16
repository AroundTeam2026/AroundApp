// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Where [FullHeightScrollColumn] puts content narrower than itself, and the height it gives it. */
@RunWith(AndroidJUnit4::class)
class ScreenLayoutsTest {
  @get:Rule val compose = createComposeRule()

  /** The left edge of an item [ITEM] wide in a column [WIDTH] wide with [PADDING] on each side. */
  private fun itemLeft(alignment: Alignment.Horizontal?): Float {
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.requiredSize(WIDTH, HEIGHT)) {
          val padding = PaddingValues(horizontal = PADDING)
          if (alignment == null) {
            FullHeightScrollColumn(contentPadding = padding) { Item() }
          } else {
            FullHeightScrollColumn(contentPadding = padding, horizontalAlignment = alignment) {
              Item()
            }
          }
        }
      }
    }
    return compose.onNodeWithTag(TAG).fetchSemanticsNode().boundsInRoot.left
  }

  @Composable
  private fun Item() {
    Box(Modifier.size(ITEM).testTag(TAG))
  }

  private fun px(dp: Dp) = with(compose.density) { dp.toPx() }

  @Test
  fun itCentresItsContentByDefault() {
    assertEquals(px((WIDTH - ITEM) / 2), itemLeft(alignment = null), 1f)
  }

  @Test
  fun aStartAlignedColumnPutsItsContentAgainstThePadding() {
    assertEquals(px(PADDING), itemLeft(Alignment.Start), 1f)
  }

  @Test
  fun itsContentGetsTheHeightInsideThePadding() {
    var height = Dp.Unspecified
    compose.setContent {
      Box(Modifier.requiredSize(WIDTH, HEIGHT)) {
        FullHeightScrollColumn(contentPadding = PaddingValues(vertical = PADDING)) { height = it }
      }
    }
    compose.waitForIdle()

    assertEquals(HEIGHT - PADDING * 2, height)
  }

  // Centred in the whole space, between the screen's side margins
  @Test
  fun centeredInScreenCentresItsContent() {
    compose.setContent {
      AroundAppTheme { CenteredInScreen { Box(Modifier.size(CONTENT_SIZE).testTag(CONTENT)) } }
    }

    val root = compose.onRoot().getBoundsInRoot()
    val content = compose.onNodeWithTag(CONTENT).getBoundsInRoot()
    assertEquals(root.left + root.right, content.left + content.right)
    assertEquals(root.top + root.bottom, content.top + content.bottom)
  }

  @Test
  fun centeredInScreenKeepsTheScreensSideMargins() {
    compose.setContent {
      AroundAppTheme {
        CenteredInScreen {
          Box(Modifier.size(width = 10_000.dp, height = CONTENT_SIZE).testTag(CONTENT))
        }
      }
    }

    val root = compose.onRoot().getBoundsInRoot()
    val content = compose.onNodeWithTag(CONTENT).getBoundsInRoot()
    assertEquals(root.left + AroundSpacing.ScreenHorizontal, content.left)
    assertEquals(root.right - AroundSpacing.ScreenHorizontal, content.right)
  }

  private companion object {
    const val TAG = "item"
    val WIDTH = 360.dp
    val HEIGHT = 640.dp
    val ITEM = 40.dp
    val PADDING = 24.dp
    const val CONTENT = "content"
    val CONTENT_SIZE = 40.dp
  }
}
