// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonLabel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.tutorial.testTagAndTarget

/**
 * The shared actions for the picked quest on its venue page and details screen. Before a proof is
 * sent, offers acceptance or proof submission; afterwards uses [ProofBar], which lets the party
 * send a new proof until the venue approves one. An approved proof needs no bar unless [footer]
 * supplies another action, such as cancellation in the details.
 */
@Composable
internal fun QuestActionBar(
    state: VenuePageUiState,
    onAccept: () -> Unit,
    onSubmitProof: (reservationId: String) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
  if (state.selectedQuest == null) return
  val proof = state.proof
  val proofStatus = proof?.status
  when {
    proofStatus == null ->
        AcceptQuestBar(
            state,
            onAccept,
            modifier,
            onSubmitProof = state.completableReservationId?.let { id -> { onSubmitProof(id) } },
            footer = footer ?: {},
        )
    proofStatus != CompletionStatus.APPROVED || footer != null ->
        ProofBar(
            proofStatus,
            modifier,
            onSendNewProof = { onSubmitProof(proof.reservationId) },
            footer = footer ?: {},
        )
  }
}

/**
 * The bar under a venue's quests once the explorer picked one: a full-width "Accept quest" button
 * and what [state] says about accepting.
 *
 * - Ready: the button calls [onAccept]. Failed: an error shows above it, and it says "Try again".
 * - Accepting: a pulsing skeleton that can't be tapped takes the button's place.
 * - Accepted: disabled, saying the venue is yet to approve. Unavailable: disabled, saying why.
 * - Waiting to send: disabled, with a note that it is sent once the device is back online.
 * - Offline: disabled; the app-wide offline banner says why.
 * - A quest that needs more people says how many, whatever the state, and that they join with the
 *   party's code. Before it is accepted, the bar says accepting starts that party: accepting alone
 *   is allowed, and the venue approves once the party is big enough.
 *
 * It draws nothing while no quest is picked. [footer] sits under the button.
 *
 * @param onSubmitProof Given once the venue approved the reservation, as in the Figma frame "Quest
 *   details · submit proof": the button then says "Submit proof" and calls it.
 */
@Composable
fun AcceptQuestBar(
    state: VenuePageUiState,
    onAccept: () -> Unit,
    modifier: Modifier = Modifier,
    onSubmitProof: (() -> Unit)? = null,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
  val quest = state.selectedQuest ?: return
  val status = state.acceptStatus
  QuestBar(modifier) {
    // One explanation of the button: an accepted quest, waiting to send or not, is done whatever
    // the listener does, and a failure can't be retried while accepting is unavailable
    when {
      status == AcceptStatus.SENDING ->
          Note(stringResource(R.string.waiting_to_send_note), C.Tag.ACCEPT_QUEST_SENDING)
      !state.acceptAvailable && status != AcceptStatus.ACCEPTED ->
          Note(stringResource(R.string.accept_quest_unavailable), C.Tag.ACCEPT_QUEST_UNAVAILABLE)
      status == AcceptStatus.FAILED ->
          Note(
              stringResource(R.string.accept_quest_failed),
              C.Tag.ACCEPT_QUEST_FAILED,
              MaterialTheme.colorScheme.error,
          )
    }
    val more = state.morePeopleNeeded
    if (more > 0) {
      Note(
          pluralStringResource(
              if (quest.questId in state.acceptedParties) R.plurals.accept_quest_party_needs_more
              else R.plurals.accept_quest_starts_party,
              more,
              more,
          ),
          C.Tag.ACCEPT_QUEST_NEEDS_MORE,
      )
    }
    if (onSubmitProof != null) SubmitProofButton(onSubmitProof)
    else AcceptQuestButton(status, enabled = state.acceptAvailable && !state.offline, onAccept)
    footer()
  }
}

/**
 * The bar of the quest details once a proof is sent. A pending or rejected proof gets "Send new
 * proof", which stays disabled without [onSendNewProof]; an approved one is final and has no
 * button. [footer] sits under it.
 *
 * @param status Where the proof stands.
 */
@Composable
fun ProofBar(
    status: CompletionStatus,
    modifier: Modifier = Modifier,
    onSendNewProof: (() -> Unit)? = null,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
  QuestBar(modifier) {
    if (status != CompletionStatus.APPROVED) {
      Button(
          onClick = { onSendNewProof?.invoke() },
          enabled = onSendNewProof != null,
          shape = AroundPillShape,
          modifier =
              Modifier.fillMaxWidth()
                  .heightIn(min = ACCEPT_BAR_BUTTON_HEIGHT)
                  .testTag(C.Tag.SEND_NEW_PROOF_BUTTON),
      ) {
        AroundButtonLabel(stringResource(R.string.send_new_proof))
      }
    }
    footer()
  }
}

/** The surface a quest's bar draws on, holding [content]. */
@Composable
private fun QuestBar(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
      modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surface, AroundCorners.BottomSheet)
          .padding(AroundSpacing.CardPadding)
          .testTag(C.Tag.ACCEPT_QUEST_BAR),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
      horizontalAlignment = Alignment.CenterHorizontally,
      content = content,
  )
}

/** The button once the venue approved the reservation: "Submit proof". */
@Composable
private fun SubmitProofButton(onSubmitProof: () -> Unit) {
  Button(
      onClick = onSubmitProof,
      shape = AroundPillShape,
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = ACCEPT_BAR_BUTTON_HEIGHT)
              .testTagAndTarget(C.Tag.SUBMIT_PROOF_BUTTON),
  ) {
    AroundButtonLabel(stringResource(R.string.submit_proof))
  }
}

/**
 * The button that accepts a quest, as [status] says: "Accept quest", a pulsing placeholder while
 * accepting, "Try again" after a failure, or, disabled, "Accepted", "Waiting to send" while the
 * server hasn't confirmed it, or "Completed" once the venue approved the proof. Without [enabled],
 * it can't be tapped. The venue page's bar and the map's nearby quests both use it.
 *
 * @param tag Tags the button, or the placeholder that stands for it.
 * @param acceptedLabel What it says once accepted; a narrow button passes a shorter one.
 */
@Composable
fun AcceptQuestButton(
    status: AcceptStatus,
    enabled: Boolean,
    onAccept: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String = C.Tag.ACCEPT_QUEST_BUTTON,
    @StringRes acceptedLabel: Int = R.string.accept_quest_accepted,
) {
  if (status == AcceptStatus.ACCEPTING) {
    AcceptingSkeleton(stringResource(R.string.accept_quest_accepting), modifier, tag)
  } else {
    AcceptButton(status, enabled, onAccept, modifier, tag, acceptedLabel)
  }
}

/**
 * The button: "Accept quest", "Try again" after a failure, or disabled once accepted, saying
 * "Waiting to send" while the server hasn't confirmed it, or "Completed".
 */
@Composable
private fun AcceptButton(
    status: AcceptStatus,
    enabled: Boolean,
    onAccept: () -> Unit,
    modifier: Modifier,
    tag: String,
    @StringRes acceptedLabel: Int,
) {
  val done =
      status == AcceptStatus.ACCEPTED ||
          status == AcceptStatus.SENDING ||
          status == AcceptStatus.COMPLETED
  Button(
      onClick = onAccept,
      enabled = enabled && !done,
      shape = AroundPillShape,
      // Accepted is done, not unavailable: container colours instead of Material's 38% fade
      colors =
          if (done) {
            ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          } else {
            ButtonDefaults.buttonColors()
          },
      modifier =
          modifier.fillMaxWidth().heightIn(min = ACCEPT_BAR_BUTTON_HEIGHT).testTagAndTarget(tag),
  ) {
    when (status) {
      AcceptStatus.ACCEPTED,
      AcceptStatus.COMPLETED -> {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = null,
            Modifier.size(CHECK_ICON_SIZE),
        )
        Spacer(Modifier.width(AroundSpacing.Small))
        AroundButtonLabel(
            stringResource(
                if (status == AcceptStatus.COMPLETED) R.string.accept_quest_completed
                else acceptedLabel
            )
        )
      }
      AcceptStatus.SENDING -> {
        Icon(
            painterResource(R.drawable.ic_cloud_upload),
            contentDescription = null,
            Modifier.size(CHECK_ICON_SIZE),
        )
        Spacer(Modifier.width(AroundSpacing.Small))
        AroundButtonLabel(stringResource(R.string.waiting_to_send))
      }
      // Without a working button there is nothing to try again
      AcceptStatus.FAILED if enabled -> AroundButtonLabel(stringResource(R.string.try_again))
      else -> AroundButtonLabel(stringResource(R.string.accept_quest))
    }
  }
}

/**
 * A pulsing placeholder in the shape of the button while the quest is being accepted, in place of a
 * spinner. It stands for the button: same [tag] and size, disabled, described as [description].
 */
@Composable
private fun AcceptingSkeleton(description: String, modifier: Modifier, tag: String) {
  val pulse = rememberInfiniteTransition(label = "accepting")
  val alpha by
      pulse.animateFloat(
          initialValue = SKELETON_ALPHA_LOW,
          targetValue = SKELETON_ALPHA_HIGH,
          animationSpec = infiniteRepeatable(tween(SKELETON_PULSE_MS), RepeatMode.Reverse),
          label = "accepting alpha",
      )
  Box(
      modifier
          .fillMaxWidth()
          .height(ACCEPT_BAR_BUTTON_HEIGHT)
          .clip(AroundPillShape)
          .background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
          .testTag(tag)
          .semantics {
            contentDescription = description
            disabled()
          }
  )
}

/** A line of explanation above the button. */
@Composable
private fun Note(
    text: String,
    tag: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  Text(
      text,
      style = AroundTextStyles.Caption,
      color = color,
      textAlign = TextAlign.Center,
      modifier = Modifier.testTag(tag),
  )
}

/** The popup's "Accept quest" button is 52 dp high. */
internal val ACCEPT_BAR_BUTTON_HEIGHT = 52.dp
private val CHECK_ICON_SIZE = 16.dp
private const val SKELETON_PULSE_MS = 800
private const val SKELETON_ALPHA_LOW = 0.14f
private const val SKELETON_ALPHA_HIGH = 0.32f
