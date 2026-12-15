// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Leads the venue to a field of the quest form that is invalid: [questField] marks each field, and
 * [show] scrolls one into view and focuses it, so its error is seen and it can be fixed at once.
 */
class QuestFormFocus {
  internal val focus = QuestFormField.entries.associateWith { FocusRequester() }
  internal val view = QuestFormField.entries.associateWith { BringIntoViewRequester() }

  /**
   * Focuses [field]'s input, which opens the keyboard for a text field, then scrolls the whole
   * field, its error included, into view. Only call it once [field] is shown, as [questField] must
   * be attached, and from a composition's scope, which has the frame clock it waits on.
   *
   * The form shrinks as the keyboard slides up, which would cover the error of a field scrolled to
   * before, so it scrolls once [keyboardOpen] says the keyboard is fully open, or after
   * [KEYBOARD_WAIT_MS] if none opens, as with a hardware keyboard. See [rememberKeyboardOpen].
   */
  suspend fun show(field: QuestFormField, keyboardOpen: () -> Boolean) {
    // The expiry opens a dialog rather than taking focus, so it is only scrolled to
    if (field != QuestFormField.REWARD_EXPIRY) {
      focus.getValue(field).requestFocus()
      withTimeoutOrNull(KEYBOARD_WAIT_MS) { snapshotFlow(keyboardOpen).first { it } }
    }
    // The tap that leads here also shows the field's error, which is drawn on the next frame:
    // wait for it, so the field is measured with its error and all of it comes into view
    withFrameNanos {}
    view.getValue(field).bringIntoView()
  }

  companion object {
    /**
     * How long [show] waits for the keyboard to open, a little longer than it takes to slide up.
     */
    const val KEYBOARD_WAIT_MS = 600L
  }
}

/**
 * Marks the composable holding [field], its error included, as where [QuestFormFocus.show] leads.
 */
fun Modifier.questField(focus: QuestFormFocus, field: QuestFormField): Modifier =
    bringIntoViewRequester(focus.view.getValue(field)).focusRequester(focus.focus.getValue(field))

/**
 * Reads whether the on-screen keyboard is fully open: it is opening or open, and has reached its
 * full height. Read in a snapshot, so [QuestFormFocus.show] can wait for it to change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberKeyboardOpen(): () -> Boolean {
  val density = LocalDensity.current
  val keyboard = WindowInsets.ime
  val target = WindowInsets.imeAnimationTarget
  return remember(density, keyboard, target) {
    {
      val height = target.getBottom(density)
      height > 0 && keyboard.getBottom(density) == height
    }
  }
}
