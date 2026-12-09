// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import com.github.aroundteam2026.aroundapp.model.quest.ProofType

/**
 * A party's proof that it completed a quest, which the venue approves or rejects. One member sends
 * it for the whole party and every member reads it.
 *
 * @property id Document id: the reservation's, see [completionId].
 * @property reservationId Id of the approved reservation, whose quest this completes.
 * @property venueId Id of the venue that owns the quest; the rules check it is the reservation's.
 * @property explorerUid Uid of the party member who sent the latest proof.
 * @property proof What the member submitted, of the quest's [ProofType].
 * @property status Lifecycle state; see [canTransition] for the allowed changes.
 * @property rejectReason Why the venue rejected it; null unless [CompletionStatus.REJECTED].
 * @property submittedAt Submission time of the latest proof, in epoch milliseconds.
 * @property pendingWrite Whether this device wrote the proof and the server hasn't confirmed it
 *   yet, e.g. offline. Only [CompletionRepository.observeForReservation] updates it; else false.
 * @throws IllegalArgumentException If rejected without a reason, or not rejected with one.
 */
data class Completion(
    val id: String,
    val reservationId: String,
    val venueId: String,
    val explorerUid: String,
    val proof: Proof,
    val status: CompletionStatus,
    val rejectReason: String?,
    val submittedAt: Long,
    val pendingWrite: Boolean = false,
) {
  init {
    require(status != CompletionStatus.REJECTED || !rejectReason.isNullOrBlank()) {
      "A rejected completion needs a reason"
    }
    require(status == CompletionStatus.REJECTED || rejectReason == null) {
      "Only a rejected completion has a reason"
    }
  }
}

/** What an explorer submits to complete a quest: a photo or a written answer, never both. */
sealed interface Proof {
  /** The kind of proof this is, which must be the quest's. */
  val type: ProofType

  /**
   * A photo taken at the venue.
   *
   * @property location The photo's `gs://` location, from [ProofPhotoRepository.upload]. It isn't a
   *   download URL: read it with [ProofPhotoRepository.download].
   * @throws IllegalArgumentException If [location] is blank or exceeds [MAX_PHOTO_LOCATION_LENGTH].
   */
  data class Photo(val location: String) : Proof {
    override val type: ProofType
      get() = ProofType.PHOTO

    init {
      require(location.isNotBlank()) { "A photo proof needs the photo's location" }
      require(location.length <= MAX_PHOTO_LOCATION_LENGTH) {
        "A photo location must be at most $MAX_PHOTO_LOCATION_LENGTH characters"
      }
    }
  }

  /**
   * A written answer.
   *
   * @property answer What the explorer wrote.
   * @throws IllegalArgumentException If [answer] is blank or exceeds [MAX_TEXT_ANSWER_LENGTH].
   */
  data class Text(val answer: String) : Proof {
    override val type: ProofType
      get() = ProofType.TEXT

    init {
      require(answer.isNotBlank()) { "A text proof needs an answer" }
      require(answer.length <= MAX_TEXT_ANSWER_LENGTH) {
        "A text answer must be at most $MAX_TEXT_ANSWER_LENGTH characters"
      }
    }
  }
}

/** Lifecycle state of a completion. */
enum class CompletionStatus {
  /** Submitted by the explorer; waiting for the venue's answer. */
  PENDING,
  /** Accepted by the venue. Final. */
  APPROVED,
  /** Declined by the venue, which can still approve it. The party can send a new proof. */
  REJECTED,
}

/**
 * The id of the party's completion of [reservationId]: the reservation's own, so every submission,
 * retried or new and by any member, writes the same document.
 */
fun completionId(reservationId: String) = reservationId

/** The longest reason a venue can give for rejecting a proof: the security rules refuse longer. */
const val MAX_REJECT_REASON_LENGTH = 300

/** The longest stored text proof allowed by the security rules. */
const val MAX_TEXT_ANSWER_LENGTH = 1000

/** The longest stored photo location allowed by the security rules. */
const val MAX_PHOTO_LOCATION_LENGTH = 2000

/**
 * Whether a completion may change from [from] to [to]: a pending one can be answered, and a venue
 * can approve one it rejected. A new proof makes a pending or rejected one pending again; an
 * approved one is final.
 */
fun canTransition(from: CompletionStatus, to: CompletionStatus): Boolean =
    when (from) {
      CompletionStatus.PENDING -> true
      CompletionStatus.REJECTED -> to != CompletionStatus.REJECTED
      CompletionStatus.APPROVED -> false
    }
