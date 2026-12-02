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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/**
 * Checks that the main button tagged [tag], whose [label] needs more than one line here (a narrow
 * screen with a large font), grew past [AroundButtonHeight] to fit it, instead of keeping a fixed
 * height and cutting the label off, and centres each of its lines.
 */
fun ComposeTestRule.assertMainButtonFitsAndCentresWrappedLabel(tag: String, label: String) {
  val layout = labelLayout(tag, label)
  assertTrue("\"$label\" should wrap on this screen", layout.lineCount > 1)
  assertFalse("\"$label\" is cut off", layout.hasVisualOverflow)
  for (line in 0 until layout.lineCount) {
    val left = layout.getLineLeft(line)
    val right = layout.size.width - layout.getLineRight(line)
    assertEquals("line ${line + 1} of \"$label\" isn't centred", left, right, 1f)
  }
  val height = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
  assertTrue(
      "$tag should be taller than AroundButtonHeight",
      height > with(density) { AroundButtonHeight.toPx() },
  )
}

/** The text layout of [label] inside the button tagged [tag], read from the label's own node. */
private fun ComposeTestRule.labelLayout(tag: String, label: String): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  // The unmerged tree: on the merged one the label's node would be the button itself
  onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
  return layouts.single()
}
