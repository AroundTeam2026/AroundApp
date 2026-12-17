// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.resources.C
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests that `Modifier.testTagAndTarget` tags its element, and marks it when a target has its tag.
 */
@RunWith(RobolectricTestRunner::class)
class TestTagAndTargetTest {
  @get:Rule val compose = createComposeRule()

  private val targets = TutorialTargets()

  private fun show(tag: String) = compose.setContent {
    CompositionLocalProvider(LocalTutorialTargets provides targets) {
      Box(Modifier.size(40.dp).testTagAndTarget(tag))
    }
  }

  @Test
  fun aTargetsTagMarksTheElementAsThatTarget() {
    show(C.Tag.DASHBOARD_ROW_APPROVE)

    compose.onNodeWithTag(C.Tag.DASHBOARD_ROW_APPROVE).assertExists()
    compose.runOnIdle { assertEquals(setOf(TutorialTarget.APPROVE_BOOKING), targets.visible) }
  }

  @Test
  fun aTagNoTargetHasOnlyTagsTheElement() {
    show(C.Tag.DASHBOARD_ROW_DECLINE)

    compose.onNodeWithTag(C.Tag.DASHBOARD_ROW_DECLINE).assertExists()
    compose.runOnIdle { assertEquals(emptySet<TutorialTarget>(), targets.visible) }
  }

  @Test
  fun everyTargetHasItsOwnTag() {
    val tags = TutorialTarget.entries.map { it.tag }

    assertEquals(tags.size, tags.toSet().size)
  }
}
