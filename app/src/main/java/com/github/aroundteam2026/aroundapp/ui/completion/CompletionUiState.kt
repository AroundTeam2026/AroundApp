// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_TEXT_ANSWER_LENGTH
import com.github.aroundteam2026.aroundapp.ui.SaveState

/**
 * What the completion screen shows: the quest and the proof it asks for, what the explorer filled
 * in, and where submitting stands.
 *
 * @property status Whether the quest is loading, ready to complete, or why it can't be.
 * @property questTitle The quest's title; empty until [status] is [CompletionFormStatus.READY].
 * @property proofType The kind of proof the quest asks for; null until it is known.
 * @property answer The written answer typed so far, for a [ProofType.TEXT] quest.
 * @property photo The photo picked so far, for a [ProofType.PHOTO] quest, or null.
 * @property saveState Where submitting stands: [SaveState.Saved] once the proof is submitted, now
 *   or earlier.
 * @property requirements What the quest asks the explorer to do; empty until [status] is
 *   [CompletionFormStatus.READY].
 * @property locationError Why the last location check blocked submitting, or null.
 * @property sentByTeammate Whether the venue approved the proof another member sent: the form is
 *   locked, and [saveState] isn't [SaveState.Saved], which is kept for this explorer's own proof.
 * @property offline Whether the device has no validated internet connection.
 * @property photoWaiting Whether a photo the party queued for the reservation still waits to
 *   upload: a new proof then replaces it through the queue, so the older one can't overwrite it.
 * @property sendingLater Whether the explorer's submit is written but not confirmed by the server,
 *   e.g. offline: the form is locked, says it is waiting to send, and stays open.
 * @property preparingPhoto Whether a taken or picked photo is being shrunk; the photo box is locked
 *   meanwhile.
 * @property photoError Why the last taken or picked photo couldn't be used, or null.
 * @property rejectReason Why the venue rejected the party's last proof, whoever sent it, so a new
 *   one can fix it; null without a proof, or once the last one is waiting or approved.
 * @property venuePicture The venue's picture, shown in the header; null while it downloads, if it
 *   fails, or if the venue has none, and the header shows its initials instead.
 */
data class CompletionUiState(
    val status: CompletionFormStatus = CompletionFormStatus.LOADING,
    val questTitle: String = "",
    val proofType: ProofType? = null,
    val answer: String = "",
    val photo: Uri? = null,
    val saveState: SaveState = SaveState.Idle,
    val requirements: String = "",
    val locationError: CompletionLocationError? = null,
    val sentByTeammate: Boolean = false,
    val offline: Boolean = false,
    val photoWaiting: Boolean = false,
    val sendingLater: Boolean = false,
    val preparingPhoto: Boolean = false,
    val photoError: ProofPhotoError? = null,
    val rejectReason: String? = null,
    val venuePicture: ImageBitmap? = null,
) {
  /**
   * Whether the form can still be changed: the quest is ready, nothing is saving, saved or waiting
   * to send, and no teammate sent the party's proof.
   */
  val isEditable: Boolean
    get() =
        status == CompletionFormStatus.READY &&
            !sentByTeammate &&
            !sendingLater &&
            (saveState == SaveState.Idle || saveState == SaveState.Failed)

  /** Whether the answer exceeds the stored-answer limit after trimming, as on submission. */
  val answerTooLong: Boolean
    get() = answer.trim().length > MAX_TEXT_ANSWER_LENGTH

  /**
   * Whether the current proof is a photo that would be queued, and sent once online, because the
   * device is offline.
   */
  val photoSentLater: Boolean
    get() = proofType == ProofType.PHOTO && offline

  /** Whether the proof the quest asks for is filled in and the form can be submitted. */
  val canSubmit: Boolean
    get() =
        isEditable &&
            when (proofType) {
              ProofType.TEXT -> answer.isNotBlank() && !answerTooLong
              ProofType.PHOTO -> photo != null
              null -> false
            }
}

/** Why a completion could not be submitted from the explorer's current location. */
enum class CompletionLocationError {
  /** The explorer is outside the quest's unlock radius. */
  TOO_FAR,
  /** A precise device or venue location could not be obtained. */
  UNAVAILABLE,
}

/** Where the completion screen stands. */
enum class CompletionFormStatus {
  /** The reservation and its quest are being fetched. */
  LOADING,
  /** The reservation is approved and the form can be filled in. */
  READY,
  /** There is nothing to complete: the reservation isn't approved (any more), or isn't there. */
  UNAVAILABLE,
  /** The reservation or its quest could not be fetched; trying again may work. */
  FAILED,
}
