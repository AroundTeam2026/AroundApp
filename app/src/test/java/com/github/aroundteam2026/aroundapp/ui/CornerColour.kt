// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals

/**
 * Asserts that the top-left pixel of the node tagged [tag] is [expected]: a screen's corner, away
 * from what it draws in its middle, is the background it paints. Needs `GraphicsMode.NATIVE`.
 */
fun SemanticsNodeInteractionsProvider.assertCornerIs(tag: String, expected: Color) {
  val corner = onNodeWithTag(tag).captureToImage().toPixelMap()[0, 0]

  assertEquals("#%08X".format(expected.toArgb()), "#%08X".format(corner.toArgb()))
}
