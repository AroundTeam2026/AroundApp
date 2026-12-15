// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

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
   */
  suspend fun show(field: QuestFormField) {
    // The expiry opens a dialog rather than taking focus, so it is only scrolled to
    if (field != QuestFormField.REWARD_EXPIRY) focus.getValue(field).requestFocus()
    // The tap that leads here also shows the field's error, which is drawn on the next frame:
    // wait for it, so the field is measured with its error and all of it comes into view
    withFrameNanos {}
    view.getValue(field).bringIntoView()
  }
}

/**
 * Marks the composable holding [field], its error included, as where [QuestFormFocus.show] leads.
 */
fun Modifier.questField(focus: QuestFormFocus, field: QuestFormField): Modifier =
    bringIntoViewRequester(focus.view.getValue(field)).focusRequester(focus.focus.getValue(field))
