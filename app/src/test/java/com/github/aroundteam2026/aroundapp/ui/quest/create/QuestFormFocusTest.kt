// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests [QuestFormFocus.show]'s wait for the keyboard. Robolectric draws no keyboard, so a state
 * stands in for [rememberKeyboardOpen]; the frame clock is moved by hand.
 */
@RunWith(RobolectricTestRunner::class)
class QuestFormFocusTest {
  @get:Rule val compose = createComposeRule()

  private val focus = QuestFormFocus()
  private val keyboardOpen = mutableStateOf(false)
  private lateinit var scope: CoroutineScope

  /** Whether [show] has scrolled, which it does last. */
  private var shown = false

  /** Draws one text field marked as [QuestFormField.TITLE], and starts showing it. */
  private fun show(field: QuestFormField = QuestFormField.TITLE) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      scope = rememberCoroutineScope()
      BasicTextField(
          "",
          {},
          Modifier.questField(focus, QuestFormField.TITLE).testTag(FIELD),
      )
    }
    compose.mainClock.advanceTimeByFrame()
    scope.launch {
      focus.show(field) { keyboardOpen.value }
      shown = true
    }
    compose.mainClock.advanceTimeByFrame()
  }

  @Test
  fun aTextFieldIsFocusedAtOnceButScrolledToOnlyOnceTheKeyboardIsOpen() {
    show()
    compose.onNodeWithTag(FIELD).assertIsFocused()
    compose.mainClock.advanceTimeBy(QuestFormFocus.KEYBOARD_WAIT_MS / 2)
    assertFalse(shown)

    // Applied as a snapshot, as a change to the window insets would be, so show() sees it
    Snapshot.withMutableSnapshot { keyboardOpen.value = true }
    compose.mainClock.advanceTimeBy(FRAMES)

    assertTrue(shown)
  }

  @Test
  fun withoutAKeyboardItIsScrolledToAfterTheWait() {
    show()
    compose.mainClock.advanceTimeBy(QuestFormFocus.KEYBOARD_WAIT_MS - FRAMES)
    assertFalse(shown)

    compose.mainClock.advanceTimeBy(2 * FRAMES)

    assertTrue(shown)
  }

  @Test
  fun theExpiryTakesNoFocusSoItDoesntWaitForTheKeyboard() {
    show(QuestFormField.REWARD_EXPIRY)
    compose.mainClock.advanceTimeBy(FRAMES)

    assertTrue(shown)
  }

  private companion object {
    const val FIELD = "field"

    /** A few frames, in milliseconds, for the state to reach [show]. */
    const val FRAMES = 64L
  }
}
