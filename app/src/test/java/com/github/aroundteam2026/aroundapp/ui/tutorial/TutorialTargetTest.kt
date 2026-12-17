// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests that `Modifier.tutorialTarget` reports its element in a tutorial, and only there. */
@RunWith(RobolectricTestRunner::class)
class TutorialTargetTest {
  @get:Rule val compose = createComposeRule()

  private val targets = TutorialTargets()

  @Test
  fun aTargetOnScreenIsVisibleWithItsBounds() {
    compose.setContent {
      CompositionLocalProvider(LocalTutorialTargets provides targets) {
        Box(Modifier.size(40.dp).tutorialTarget(TutorialTarget.MAP_TAB))
      }
    }

    compose.runOnIdle {
      assertEquals(setOf(TutorialTarget.MAP_TAB), targets.visible)
      val side = with(compose.density) { 40.dp.toPx() }
      assertEquals(Size(side, side), targets.boundsOf(TutorialTarget.MAP_TAB)?.size)
    }
  }

  @Test
  fun aTargetThatLeavesTheScreenIsNoLongerVisible() {
    var shown by mutableStateOf(true)
    compose.setContent {
      CompositionLocalProvider(LocalTutorialTargets provides targets) {
        if (shown) Box(Modifier.size(40.dp).tutorialTarget(TutorialTarget.MAP_TAB))
      }
    }
    compose.runOnIdle { assertEquals(setOf(TutorialTarget.MAP_TAB), targets.visible) }

    shown = false

    compose.runOnIdle {
      assertEquals(emptySet<TutorialTarget>(), targets.visible)
      assertNull(targets.boundsOf(TutorialTarget.MAP_TAB))
    }
  }

  @Test
  fun anElementWhoseTargetChangesReportsTheNewOneAtOnce() {
    var target by mutableStateOf(TutorialTarget.NEARBY_QUEST_CARD)
    compose.setContent {
      CompositionLocalProvider(LocalTutorialTargets provides targets) {
        Box(Modifier.size(40.dp).tutorialTarget(target))
      }
    }
    compose.runOnIdle { assertEquals(setOf(TutorialTarget.NEARBY_QUEST_CARD), targets.visible) }

    target = TutorialTarget.ACCEPT_QUEST

    compose.runOnIdle { assertEquals(setOf(TutorialTarget.ACCEPT_QUEST), targets.visible) }
  }

  @Test
  fun aTargetOutsideTheWindowIsNotVisible() {
    compose.setContent {
      CompositionLocalProvider(LocalTutorialTargets provides targets) {
        Box(Modifier.offset(y = 5000.dp).size(40.dp).tutorialTarget(TutorialTarget.MAP_TAB))
      }
    }

    compose.runOnIdle { assertEquals(emptySet<TutorialTarget>(), targets.visible) }
  }

  @Test
  fun outsideATutorialTheModifierDoesNothing() {
    var target by mutableStateOf(TutorialTarget.MAP_TAB)
    compose.setContent { Box(Modifier.size(40.dp).testTag(TAG).tutorialTarget(target)) }
    compose.onNodeWithTag(TAG).assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)

    target = TutorialTarget.ACCEPT_QUEST

    compose.onNodeWithTag(TAG).assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)
    compose.runOnIdle { assertEquals(emptySet<TutorialTarget>(), targets.visible) }
  }

  @Test
  fun theModifierShowsItsTargetInTheInspector() {
    val element = Modifier.tutorialTarget(TutorialTarget.MAP_TAB) as InspectableValue

    assertEquals("tutorialTarget", element.nameFallback)
    assertEquals(TutorialTarget.MAP_TAB, element.valueOverride)
  }

  private companion object {
    const val TAG = "target"
  }
}
