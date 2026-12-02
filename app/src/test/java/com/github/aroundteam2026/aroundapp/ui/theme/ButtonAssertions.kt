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

/**
 * Checks that the button tagged [tag] grew past its [minHeight] to fit its [label] at a large font,
 * instead of keeping a fixed height and cutting the label off, and that each line of a wrapped
 * label is centred.
 *
 * @param wraps whether [label] needs more than one line here (a narrow screen with a large font);
 *   false for a label kept on one line, which must then only not be cut off at the top or bottom.
 */
fun ComposeTestRule.assertButtonFitsAndCentresItsLabel(
    tag: String,
    label: String,
    minHeight: Dp = AroundButtonHeight,
    wraps: Boolean = true,
) {
  val layout = labelLayout(tag, label)
  if (wraps) {
    assertTrue("\"$label\" should wrap on this screen", layout.lineCount > 1)
    assertFalse("\"$label\" is cut off", layout.hasVisualOverflow)
  } else {
    assertFalse("\"$label\" is cut off", layout.didOverflowHeight)
  }
  // A single line is centred by the button itself; a wrapped one needs the label's own alignment
  if (layout.lineCount > 1) {
    for (line in 0 until layout.lineCount) {
      val left = layout.getLineLeft(line)
      val right = layout.size.width - layout.getLineRight(line)
      assertEquals("line ${line + 1} of \"$label\" isn't centred", left, right, 1f)
    }
  }
  val height = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
  assertTrue("$tag should be taller than $minHeight", height > with(density) { minHeight.toPx() })
}

/** The text layout of [label] inside the button tagged [tag], read from the label's own node. */
private fun ComposeTestRule.labelLayout(tag: String, label: String): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  // The unmerged tree: on the merged one the label's node would be the button itself
  onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
  return layouts.single()
}
