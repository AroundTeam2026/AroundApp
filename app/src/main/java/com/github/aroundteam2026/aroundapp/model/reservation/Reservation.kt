// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

/**
 * A party's booking of a time slot to take a quest, which the venue approves or rejects. Its
 * members are each a `PartyMember`, read through `PartyRepository`.
 *
 * @property id Document id, assigned by the repository.
 * @property questId Id of the quest being booked.
 * @property venueId Id of the venue that owns the quest, equal to the venue owner's uid.
 * @property slotStart Start of the booked slot, in epoch milliseconds.
 * @property status Lifecycle state; see [canTransition] for the allowed changes.
 * @property createdAt Creation time, in epoch milliseconds.
 * @property explorerName Creator's display name, copied from their profile at booking to save the
 *   venue a read; not updated on rename. Empty for reservations made before it was stored.
 * @property partyCode Code the creator shares so friends can join, set by the repository on
 *   creation and never changed. Null for reservations made before party codes.
 * @property approvedAt When the venue approved it, in epoch milliseconds, set by the repository and
 *   kept if it is cancelled later. Null before approval and for those approved by v0.1.5 or older.
 * @property pendingWrite Whether this device wrote the reservation and the server hasn't confirmed
 *   it yet, e.g. offline, including when joining its party, which writes it too. Only the
 *   explorer's per-reservation listeners update it; else false.
 */
data class Reservation(
    val id: String,
    val questId: String,
    val venueId: String,
    val slotStart: Long,
    val status: ReservationStatus,
    val createdAt: Long,
    val explorerName: String = "",
    val partyCode: String? = null,
    val approvedAt: Long? = null,
    val pendingWrite: Boolean = false,
)

/**
 * The pending reservation an explorer makes by accepting the quest [questId] of [venueId], named
 * [explorerName] as in their profile. Accepting doesn't pick a slot yet, so [bookQuest] passes the
 * tap's time as [slotStart]: a pending reservation with a past one must not be treated as expired.
 * [ReservationRepository.createReservation] replaces its id, creation time and party code.
 */
fun newPendingReservation(
    questId: String,
    venueId: String,
    explorerName: String,
    slotStart: Long,
) =
    Reservation(
        id = "",
        questId = questId,
        venueId = venueId,
        slotStart = slotStart,
        status = ReservationStatus.PENDING,
        createdAt = slotStart,
        explorerName = explorerName,
    )

/** Lifecycle state of a reservation. */
enum class ReservationStatus {
  /** Requested by the explorers; waiting for the venue's answer. */
  PENDING,
  /** Accepted by the venue. */
  APPROVED,
  /** Declined by the venue. Final. */
  REJECTED,
  /** Withdrawn by its creator, or by the venue while pending. Final. */
  CANCELLED,
}

/**
 * Whether a reservation with this status still stands: pending or approved. Exhaustive, so a new
 * status doesn't compile until it is decided here.
 */
val ReservationStatus.isActive: Boolean
  get() =
      when (this) {
        ReservationStatus.PENDING,
        ReservationStatus.APPROVED -> true
        ReservationStatus.REJECTED,
        ReservationStatus.CANCELLED -> false
      }

/**
 * Whether a reservation may change from [from] to [to]: a pending one can be approved, rejected or
 * cancelled, an approved one only cancelled, and rejected and cancelled ones never change.
 */
fun canTransition(from: ReservationStatus, to: ReservationStatus): Boolean =
    when (from) {
      ReservationStatus.PENDING ->
          to == ReservationStatus.APPROVED ||
              to == ReservationStatus.REJECTED ||
              to == ReservationStatus.CANCELLED
      ReservationStatus.APPROVED -> to == ReservationStatus.CANCELLED
      ReservationStatus.REJECTED,
      ReservationStatus.CANCELLED -> false
    }
