// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests the tutorial's banner and highlight over a screen. */
@RunWith(RobolectricTestRunner::class)
class TutorialOverlayTest {
  @get:Rule val compose = createComposeRule()

  private fun showBanner(
      finished: Boolean = false,
      onLeave: () -> Unit = {},
      onFinish: () -> Unit = {},
  ) {
    compose.setContent {
      AroundAppTheme {
        TutorialOverlay(2, 6, INSTRUCTION, finished, target = null, onLeave, onFinish) {}
      }
    }
  }

  @Test
  fun theBannerSaysItIsPracticeWhichStepAndWhatToDo() {
    showBanner()

    compose.onNodeWithText("Practice · step 2 of 6").assertIsDisplayed()
    compose.onNodeWithText(INSTRUCTION).assertIsDisplayed()
  }

  @Test
  fun leaveEndsTheTutorialAndThereIsNoFinish() {
    var left = false
    showBanner(onLeave = { left = true })

    compose.onNodeWithTag(C.Tag.TUTORIAL_FINISH).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE).performClick()

    assertTrue(left)
  }

  @Test
  fun onceFinishedTheBannerOffersFinishInsteadOfLeave() {
    var finished = false
    showBanner(finished = true, onFinish = { finished = true })

    compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.TUTORIAL_FINISH).performClick()

    assertTrue(finished)
  }

  @Test
  fun theBannerIsReadOutWhenItsStepChanges() {
    showBanner()

    compose
        .onNodeWithTag(C.Tag.TUTORIAL_BANNER)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  @Test
  fun theHighlightSurroundsTheTargetWithoutBlockingItsTaps() {
    val targets = TutorialTargets()
    var taps = 0
    compose.setContent {
      AroundAppTheme {
        CompositionLocalProvider(LocalTutorialTargets provides targets) {
          val target = targets.boundsOf(TutorialTarget.ACCEPT_QUEST)
          TutorialOverlay(
              2,
              6,
              INSTRUCTION,
              finished = false,
              target,
              onLeave = {},
              onFinish = {},
          ) {
            Box(Modifier.padding(start = 20.dp, top = 100.dp)) {
              Box(
                  Modifier.size(200.dp, 54.dp)
                      .testTag(TARGET)
                      .tutorialTarget(TutorialTarget.ACCEPT_QUEST)
                      .clickable { taps++ }
              )
            }
          }
        }
      }
    }

    val target = compose.onNodeWithTag(TARGET).getUnclippedBoundsInRoot()
    val ring = compose.onNodeWithTag(C.Tag.TUTORIAL_HIGHLIGHT).getUnclippedBoundsInRoot()
    assertDp(target.left - 6.dp, ring.left)
    assertDp(target.top - 6.dp, ring.top)
    assertDp(target.right + 6.dp, ring.right)
    assertDp(target.bottom + 6.dp, ring.bottom)

    compose.onNodeWithTag(TARGET).performClick()

    compose.runOnIdle { assertEquals(1, taps) }
  }

  private fun assertDp(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 0.5f)

  private companion object {
    const val INSTRUCTION = "Accept it to book your spot."
    const val TARGET = "target"
  }
}
