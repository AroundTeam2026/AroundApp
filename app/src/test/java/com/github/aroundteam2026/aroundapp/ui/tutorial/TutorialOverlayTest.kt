// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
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
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LANDSCAPE_PHONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
  fun inLandscapeTheBannerStaysClearOfTheBarsOnItsSides() {
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      AroundAppTheme {
        TutorialOverlay(2, 6, INSTRUCTION, finished = false, target = null, {}, {}) {}
      }
    }
    compose.waitForIdle()
    val instruction = compose.onNodeWithText(INSTRUCTION, useUnmergedTree = true)
    val leave = compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE)
    val (start, end) =
        instruction.getUnclippedBoundsInRoot().left to leave.getUnclippedBoundsInRoot().right

    val bars =
        WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(CUTOUT, 0, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, NAV_BAR, 0))
            .build()
    compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, bars) }
    compose.waitForIdle()

    with(compose.density) {
      assertDp(start + CUTOUT.toDp(), instruction.getUnclippedBoundsInRoot().left)
      assertDp(end - NAV_BAR.toDp(), leave.getUnclippedBoundsInRoot().right)
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscapeLeaveSitsBesideTheTextInALowBanner() {
    showBanner()

    assertLowBannerWith(C.Tag.TUTORIAL_LEAVE)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscapeFinishSitsBesideTheTextInALowBanner() {
    var finished = false
    showBanner(finished = true, onFinish = { finished = true })

    assertLowBannerWith(C.Tag.TUTORIAL_FINISH)
    compose.onNodeWithTag(C.Tag.TUTORIAL_FINISH).performClick()
    assertTrue(finished)
  }

  /** Checks that [button] is after the instruction, and that the banner is low. */
  private fun assertLowBannerWith(button: String) {
    val text = compose.onNodeWithText(INSTRUCTION, useUnmergedTree = true)
    val bounds = compose.onNodeWithTag(button).assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue(text.getUnclippedBoundsInRoot().right <= bounds.left)
    val banner = compose.onNodeWithTag(C.Tag.TUTORIAL_BANNER).getUnclippedBoundsInRoot()
    assertTrue("The banner is ${banner.bottom} tall", banner.bottom <= LOW_BANNER_HEIGHT)
  }

  @Test
  fun theHighlightSurroundsTheTargetWithoutBlockingItsTaps() {
    var taps = 0
    showHighlightAround(
        Modifier.padding(start = 20.dp, top = 100.dp).size(200.dp, 54.dp).clickable { taps++ }
    )

    assertRingAroundTarget()
    compose.onNodeWithTag(TARGET).performClick()

    compose.runOnIdle { assertEquals(1, taps) }
  }

  @Test
  fun theHighlightGoesAllAroundATargetAsWideAsTheScreen() {
    showHighlightAround(Modifier.fillMaxWidth().height(54.dp))

    assertRingAroundTarget()
  }

  /** Shows a step whose target is a box with [modifier], highlighted. */
  private fun showHighlightAround(modifier: Modifier) {
    val targets = TutorialTargets()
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
            Box(modifier.testTag(TARGET).tutorialTarget(TutorialTarget.ACCEPT_QUEST))
          }
        }
      }
    }
  }

  /** Checks that the highlight is 6 dp around the target on every side. */
  private fun assertRingAroundTarget() {
    val target = compose.onNodeWithTag(TARGET).getUnclippedBoundsInRoot()
    val ring = compose.onNodeWithTag(C.Tag.TUTORIAL_HIGHLIGHT).getUnclippedBoundsInRoot()
    assertDp(target.left - 6.dp, ring.left)
    assertDp(target.top - 6.dp, ring.top)
    assertDp(target.right + 6.dp, ring.right)
    assertDp(target.bottom + 6.dp, ring.bottom)
  }

  private fun assertDp(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 0.5f)

  private companion object {
    const val INSTRUCTION = "Accept it to book your spot."
    const val TARGET = "target"

    /** Upright, the banner is at least 100 dp tall, and 166 dp with "Finish". */
    val LOW_BANNER_HEIGHT = 80.dp

    /** How wide the camera's cutout and the navigation bar are, on either side, in pixels. */
    const val CUTOUT = 30
    const val NAV_BAR = 48
  }
}
