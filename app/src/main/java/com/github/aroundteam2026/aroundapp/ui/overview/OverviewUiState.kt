// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.CancelStatus
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar

/**
 * What the Quests tab's overview and the quest history show: the quests the explorer accepted. The
 * tab shows the [activeRows], the history the [completedRows].
 *
 * @property status Whether the overview is loading, shown, or failed.
 * @property rows One row per pending or approved reservation whose quest and venue still exist,
 *   completed ones included, soonest slot first. Empty until [status] is [OverviewStatus.LOADED],
 *   and may stay empty then.
 * @property cancellingIds Ids of the reservations being cancelled right now, among [rows].
 * @property failedCancelIds Ids of the reservations whose last cancel failed, among [rows].
 * @property offline Whether the device is offline, so cancelling, which needs a connection, is
 *   unavailable.
 */
data class OverviewUiState(
    val status: OverviewStatus = OverviewStatus.LOADING,
    val rows: List<OverviewRow> = emptyList(),
    val cancellingIds: Set<String> = emptySet(),
    val failedCancelIds: Set<String> = emptySet(),
    val offline: Boolean = false,
    /** The reservations whose unsent proof is being tried again. */
    val retryingProofIds: Set<String> = emptySet(),
    /** The reservations whose unsent proof couldn't be tried again, e.g. as its photo is gone. */
    val failedProofRetryIds: Set<String> = emptySet(),
) {
  /** The [rows] still to do, for the Quests tab: all but the completed ones, in order. */
  val activeRows: List<OverviewRow> = rows.filterNot { it.status == OverviewRowStatus.COMPLETED }

  /**
   * The [rows] of the quest history: the quests whose proof the venue approved, the most recently
   * completed first, ties going to the smallest id.
   */
  val completedRows: List<OverviewRow> =
      rows
          .filter { it.status == OverviewRowStatus.COMPLETED }
          .sortedWith(
              compareByDescending<OverviewRow> { it.completedAt }.thenBy { it.reservationId }
          )

  /** How trying the unsent proof of the reservation [reservationId] again stands, for its card. */
  fun proofRetryOf(reservationId: String): ProofRetryStatus =
      when (reservationId) {
        in retryingProofIds -> ProofRetryStatus.RETRYING
        in failedProofRetryIds -> ProofRetryStatus.FAILED
        else -> ProofRetryStatus.NONE
      }

  /** How cancelling the reservation [reservationId] stands, for its card. */
  fun cancelStatusOf(reservationId: String): CancelStatus =
      when (reservationId) {
        in cancellingIds -> CancelStatus.CANCELLING
        in failedCancelIds -> CancelStatus.FAILED
        else -> CancelStatus.NONE
      }
}

/**
 * One accepted quest in the overview: the reservation, with its quest and venue.
 *
 * @property reservationId Id of the reservation the row shows.
 * @property questId Id of the accepted quest.
 * @property venueId Id of the quest's venue, whose page a tap opens with the quest's details.
 * @property questTitle The quest's title.
 * @property reward The quest's reward, or null if it has none.
 * @property venueName The venue's name.
 * @property address The venue's street address, or null if it gave none.
 * @property avatar What the row shows for the venue: its picture once downloaded, else its
 *   initials.
 * @property slotStart Start of the booked slot, in epoch milliseconds.
 * @property partySize How many explorers the party has, the explorer included.
 * @property status Whether the venue has approved the reservation yet, and then the proof.
 * @property proofSender Who sent the party's proof, when another member did; null when the explorer
 *   did, or there is none.
 * @property leave Whether the explorer joined the party rather than created it, so they leave it
 *   instead of cancelling the reservation for everyone. Null when their membership isn't found, so
 *   which one is safe isn't known: the row then offers neither.
 */
data class OverviewRow(
    val reservationId: String,
    val questId: String,
    val venueId: String,
    val questTitle: String,
    val reward: Reward?,
    val venueName: String,
    val address: String?,
    val avatar: VenueAvatar,
    val slotStart: Long,
    val partySize: Int,
    val status: OverviewRowStatus,
    val proofSender: ProofSender? = null,
    val leave: Boolean? = false,
    /** Why its queued proof wasn't sent, while [status] is [OverviewRowStatus.PROOF_NOT_SENT]. */
    val proofFailure: UploadFailure? = null,
    /**
     * When the proof the venue approved was sent, in epoch milliseconds, while [status] is
     * [OverviewRowStatus.COMPLETED]; null otherwise. The quest history is sorted by it.
     */
    val completedAt: Long? = null,
)

/** Where the overview stands. */
enum class OverviewStatus {
  /** The explorer's reservations, their quests and venues are being fetched. */
  LOADING,
  /** The rows are shown, even when there are none. */
  LOADED,
  /** Something could not be fetched; [OverviewViewModel.retry] tries again. */
  FAILED,
}

/**
 * Where a row's reservation stands with its venue, then, once approved, where the party's proof
 * stands.
 *
 * @property cancellable Whether the explorer can still cancel the reservation: not once their party
 *   sent its proof.
 * @property proofReplaceable Whether the party can send a new proof: while the venue hasn't
 *   answered it, and after it rejected it.
 */
enum class OverviewRowStatus(val cancellable: Boolean, val proofReplaceable: Boolean = false) {
  /**
   * The server hasn't confirmed the reservation yet, as when it was accepted offline: it is sent
   * once the device is online. Nothing is there to cancel until then.
   */
  SENDING(cancellable = false),
  /** Pending: the venue hasn't answered yet. */
  WAITING(cancellable = true),
  /** The venue approved it, and the party hasn't sent a proof yet. */
  APPROVED(cancellable = true),
  /**
   * The explorer took a photo proof offline: it is queued, and uploads and is sent once online.
   * Until it is sent the party has no proof, so it can be cancelled, as on the venue's page.
   */
  UPLOAD_WAITING(cancellable = true),
  /** A member of the party sent the proof; the venue hasn't answered it yet. */
  PROOF_SENT(cancellable = false, proofReplaceable = true),
  /** The venue approved the proof: the quest is done. */
  COMPLETED(cancellable = false),
  /** The venue rejected the proof. */
  PROOF_REJECTED(cancellable = false, proofReplaceable = true),
  /**
   * The photo proof queued offline failed for good and wasn't sent. The party has no proof the
   * venue sees, so it can be cancelled, as [UPLOAD_WAITING]; a new proof can replace it, and a
   * [UploadFailure.RETRYABLE] one can be tried again.
   */
  PROOF_NOT_SENT(cancellable = true, proofReplaceable = true),
}

/** Where trying a row's unsent proof again stands. */
enum class ProofRetryStatus {
  NONE,
  RETRYING,
  /** The queue couldn't take it again, e.g. as its photo is no longer kept. */
  FAILED,
}
