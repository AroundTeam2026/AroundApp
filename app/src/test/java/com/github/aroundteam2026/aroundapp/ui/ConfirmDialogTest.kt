// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests the shared dialog that asks before an action that can't be undone (#1065). */
@RunWith(RobolectricTestRunner::class)
class ConfirmDialogTest {
  @get:Rule val compose = createComposeRule()

  /** What the dialog was asked to do, in order. */
  private val calls = mutableListOf<String>()

  private fun show() {
    compose.setContent {
      AroundAppTheme {
        ConfirmDialog(
            TEXTS,
            onConfirm = { calls += CONFIRM },
            onDismiss = { calls += DISMISS },
            confirmTag = CONFIRM,
            keepTag = KEEP,
        )
      }
    }
  }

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
  }
}
