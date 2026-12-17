// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.tutorial.testTagAndTarget

/**
 * The words of a [ConfirmDialog].
 *
 * @property title The question, e.g. "Archive this quest?"
 * @property text What confirming does.
 * @property confirm The button that goes ahead, e.g. "Archive".
 * @property keep The button that changes nothing, e.g. "Keep it".
 */
@Immutable
data class ConfirmDialogTexts(
    val title: String,
    val text: String,
    val confirm: String,
    val keep: String,
)

/**
 * Asks before an action that can't be undone, such as archiving a quest or discarding a form:
 * [texts]' question, with its confirm button, in the error colour if [destructive], and its keep
 * button. Every way out closes it through [onDismiss]: either button, Back, or a tap outside.
 * Confirming then calls [onConfirm].
 *
 * @param texts What the dialog says.
 * @param onConfirm Called once the user confirms, after [onDismiss].
 * @param onDismiss Called whenever the dialog closes.
 * @param confirmTag The confirm button's test tag; a tutorial can wait for it when it is a
 *   [com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget]'s.
 * @param keepTag The keep button's test tag.
 * @param modifier Applies to the dialog.
 * @param destructive Whether confirming loses something, as declining a reservation does: its
 *   button is then in the error colour. Approving one isn't, so its button keeps the accent colour.
 */
@Composable
fun ConfirmDialog(
    texts: ConfirmDialogTexts,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmTag: String,
    keepTag: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = true,
) {
  AlertDialog(
      onDismissRequest = onDismiss,
      confirmButton = {
        AroundTextButton(
            onClick = {
              onDismiss()
              onConfirm()
            },
            contentColor =
                if (destructive) MaterialTheme.colorScheme.error else AroundTheme.colors.accentText,
            modifier = Modifier.testTagAndTarget(confirmTag),
        ) {
          Text(texts.confirm)
        }
      },
      dismissButton = {
        AroundTextButton(onClick = onDismiss, modifier = Modifier.testTag(keepTag)) {
          Text(texts.keep)
        }
      },
      title = { Text(texts.title) },
      text = { Text(texts.text) },
      modifier = modifier,
  )
}
