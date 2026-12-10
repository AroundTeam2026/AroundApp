// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** A narrow phone, in English, for `@Config(qualifiers = …)`: half its width fits few words. */
const val NARROW_PHONE = "en-w320dp-h917dp-mdpi"

/** A very narrow screen, for labels that still fit on one line on [NARROW_PHONE]. */
const val VERY_NARROW_PHONE = "en-w240dp-h917dp-mdpi"

/** A phone turned to landscape, for `@Config(qualifiers = …)`: a full-screen form doesn't fit. */
const val LANDSCAPE_PHONE = "w640dp-h360dp-mdpi"

/** The largest font scale, for `@Config(fontScale = …)`: most labels then need a second line. */
const val LARGE_FONT = 2f

/**
 * Checks that the button tagged [tag] grew past its [minHeight] to fit its [label] at a large font,
 * instead of keeping a fixed height and cutting the label off, and that each line of a wrapped
 * label is centred. The test sets a narrow screen and a large font, so that [label] wraps.
 */
fun ComposeTestRule.assertButtonFitsAndCentresItsLabel(
    tag: String,
    label: String,
    minHeight: Dp = AroundButtonHeight,
) {
  val layout = labelLayout(tag, label)
  assertTrue("\"$label\" should wrap on this screen", layout.lineCount > 1)
  assertFalse("\"$label\" is cut off", layout.hasVisualOverflow)
  // The button centres the label's box, but only the label's own alignment centres its lines
  for (line in 0 until layout.lineCount) {
    val left = layout.getLineLeft(line)
    val right = layout.size.width - layout.getLineRight(line)
    assertEquals("line ${line + 1} of \"$label\" isn't centred", left, right, 1f)
  }
  assertTrue(
      "$tag should be taller than $minHeight",
      height(tag) > with(density) { minHeight.toPx() },
  )
}

/**
 * Checks that [text], inside the node tagged [tag], shows whole: neither cut off with an ellipsis
 * nor overflowing. The test needs native graphics, so that the text is really measured.
 */
fun ComposeTestRule.assertShowsWhole(tag: String, text: String) {
  val layout = labelLayout(tag, text)
  val needed = layout.multiParagraph.intrinsics.maxIntrinsicWidth
  val widths = "needs $needed px, got ${layout.size.width} px"
  assertFalse("\"$text\" is ellipsized: $widths", layout.isLineEllipsized(0))
  // Not didOverflowWidth: a text sized to itself can "overflow" by a rounding error (#852)
  assertTrue("\"$text\" is too wide: $widths", needed <= layout.size.width + WIDTH_TOLERANCE_PX)
  assertFalse("\"$text\" overflows its height: $widths", layout.didOverflowHeight)
}

/** How far a text's measured width may pass its box's whole pixels, from rounding alone. */
private const val WIDTH_TOLERANCE_PX = 1f

/**
 * Checks that the buttons tagged [first] and [second], side by side, are as tall as each other,
 * even when only one of their labels wraps.
 */
fun ComposeTestRule.assertSameHeight(first: String, second: String) {
  val heights = listOf(first, second).map { height(it) }
  assertEquals("$first and $second should be as tall as each other", heights[0], heights[1], 0.5f)
}

/**
 * Checks that the button tagged [tag] takes [height] in its parent's layout. Its own bounds can't
 * show that: Material puts its 48 dp touch-target padding around them, in the layout node.
 */
fun ComposeTestRule.assertTakesHeight(tag: String, height: Dp) {
  val taken = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.height
  assertEquals(
      "$tag should take $height in its parent",
      with(density) { height.toPx() },
      taken.toFloat(),
      0.5f,
  )
}

private fun ComposeTestRule.height(tag: String) =
    onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height

/** The text layout of [label] inside the node tagged [tag], read from the label's own node. */
private fun ComposeTestRule.labelLayout(tag: String, label: String): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  // The unmerged tree: on the merged one the label's node would be the tagged node itself
  onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
  return layouts.single()
}
