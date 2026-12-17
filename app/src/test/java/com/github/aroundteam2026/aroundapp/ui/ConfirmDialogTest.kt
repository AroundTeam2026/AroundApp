// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Tests the shared dialog that asks before an action that can't be undone (#1065). */
@RunWith(RobolectricTestRunner::class)
// Draws the dialog, to read its button's colour
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConfirmDialogTest {
  @get:Rule val compose = createComposeRule()

  /** What the dialog was asked to do, in order. */
  private val calls = mutableListOf<String>()

  /** The theme's error colour, as the last [show] drew it. */
  private var error = Color.Unspecified

  private fun show(destructive: Boolean? = null) {
    compose.setContent {
      AroundAppTheme {
        error = MaterialTheme.colorScheme.error
        val confirm = { calls += CONFIRM }
        val dismiss = { calls += DISMISS }
        // null leaves the default, which the three older dialogs rely on
        if (destructive == null) ConfirmDialog(TEXTS, confirm, dismiss, CONFIRM, KEEP)
        else ConfirmDialog(TEXTS, confirm, dismiss, CONFIRM, KEEP, destructive = destructive)
      }
    }
  }

  /** Whether some pixel of the confirm button's label is in the theme's error colour. */
  private fun confirmIsInTheErrorColour(): Boolean {
    val pixels = compose.onNodeWithTag(CONFIRM).captureToImage().toPixelMap()
    return (0 until pixels.width).any { x ->
      (0 until pixels.height).any { y -> pixels[x, y].isCloseTo(error) }
    }
  }

  private fun Color.isCloseTo(other: Color) =
      abs(red - other.red) < COLOUR_SLACK &&
          abs(green - other.green) < COLOUR_SLACK &&
          abs(blue - other.blue) < COLOUR_SLACK

  @Test
  fun itAsksItsQuestion() {
    show()

    compose.onNodeWithText(TEXTS.title).assertIsDisplayed()
    compose.onNodeWithText(TEXTS.text).assertIsDisplayed()
    compose.onNodeWithText(TEXTS.confirm).assertIsDisplayed()
    compose.onNodeWithText(TEXTS.keep).assertIsDisplayed()
  }

  // Closed first, so a confirm that leaves the screen doesn't leave the dialog behind
  @Test
  fun confirmingClosesItThenConfirms() {
    show()

    compose.onNodeWithTag(CONFIRM).performClick()

    assertEquals(listOf(DISMISS, CONFIRM), calls)
  }

  @Test
  fun keepingOnlyClosesIt() {
    show()

    compose.onNodeWithTag(KEEP).performClick()

    assertEquals(listOf(DISMISS), calls)
  }

  @Test
  fun byDefaultItsConfirmIsInTheErrorColour() {
    show()

    assertTrue(confirmIsInTheErrorColour())
  }

  @Test
  fun aConfirmThatLosesNothingIsNotInTheErrorColour() {
    show(destructive = false)

    assertFalse(confirmIsInTheErrorColour())
  }

  @Test
  fun backOnlyClosesIt() {
    show()

    Espresso.pressBack()
    compose.waitForIdle()

    assertEquals(listOf(DISMISS), calls)
  }

  private companion object {
    val TEXTS =
        ConfirmDialogTexts("Archive this quest?", "Explorers won't see it.", "Archive", "Keep it")
    const val CONFIRM = "confirm"
    const val KEEP = "keep"
    const val DISMISS = "dismiss"
    /** How far a channel may be from the error colour's, for the label's antialiased edges. */
    const val COLOUR_SLACK = 0.05f
  }
}
