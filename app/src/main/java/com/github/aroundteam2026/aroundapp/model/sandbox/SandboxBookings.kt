// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_ALPHABET
import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_HALF
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.party.canTransition
import com.github.aroundteam2026.aroundapp.model.party.createdParty
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.party.meetsPartySize
import com.github.aroundteam2026.aroundapp.model.party.partyCapacity
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.canTransition
import com.github.aroundteam2026.aroundapp.model.reservation.isActive

// What the server does about bookings and parties: who may change what, as firestore.rules decide,
// and what changes along with it. The user's screens reach these through
// SandboxReservationRepository
// and SandboxPartyRepository; a tutorial's actors call them directly, as the other side.

/**
 * Books [reservation]'s quest for [creatorUid], who becomes the first member of its party. Both get
 * the same time, which is how the app tells who made a booking ([createdParty]). Its id, creation
 * time, status, party code and approval time are ignored.
 *
 * @return The new reservation's id, or a failure: [NoSuchElementException] if the quest is missing,
 *   or [IllegalStateException] if it isn't an active one of its venue.
 */
fun SandboxWorld.book(reservation: Reservation, creatorUid: String): Result<String> {
  val id = newId()
  val time = now()
  return write { world ->
    val quest = world.requireQuest(reservation.questId)
    check(quest.status == QuestStatus.ACTIVE && quest.venueId == reservation.venueId) {
      "Quest ${quest.id} isn't an active quest of ${reservation.venueId}"
    }
    val booked =
        reservation.copy(
            id = id,
            status = ReservationStatus.PENDING,
            createdAt = time,
            partyCode = world.freePartyCode(),
            approvedAt = null,
            pendingWrite = false,
        )
    world.copy(
        reservations = world.reservations + booked,
        members = world.members + joinedMember(id, creatorUid, time),
    )
  }
      .map { id }
}

/** The venue approves the pending booking [reservationId], as [changeBooking]. */
fun SandboxWorld.approveBooking(reservationId: String): Result<Unit> =
    changeBooking(reservationId, ReservationStatus.APPROVED)

/** The venue declines the pending booking [reservationId], as [changeBooking]. */
fun SandboxWorld.declineBooking(reservationId: String): Result<Unit> =
    changeBooking(reservationId, ReservationStatus.REJECTED)

/**
 * Moves the booking [reservationId] to [status]; approving it also stores when. Doesn't check who
 * asks: in a tutorial, the user only has the buttons of their own role.
 *
 * @return Success, or a failure: [NoSuchElementException] if there is no such booking, or its quest
 *   is missing when approving, or [IllegalStateException] if [canTransition] forbids the change,
 *   the party doesn't have the size its quest asks for, or it cancels after sending a proof.
 */
internal fun SandboxWorld.changeBooking(
    reservationId: String,
    status: ReservationStatus,
): Result<Unit> {
  val time = now()
  return write { world ->
    val current = world.reservation(reservationId)
    check(canTransition(current.status, status)) { "${current.status} cannot become $status" }
    if (status == ReservationStatus.CANCELLED) world.requireNoProof(reservationId)
    val approves = status == ReservationStatus.APPROVED
    if (approves) {
      val joined = world.joinedCount(reservationId)
      check(world.requireQuest(current.questId).meetsPartySize(joined)) {
        "A party of $joined doesn't have the size of quest ${current.questId}"
      }
    }
    val changed =
        current.copy(status = status, approvedAt = if (approves) time else current.approvedAt)
    world.copy(reservations = world.reservations.replace({ it.id == reservationId }) { changed })
  }
}

/**
 * [uid] joins the party of the pending booking [reservationId], after its creator.
 *
 * @return Success, or a failure: [NoSuchElementException] if there is no such booking or its quest
 *   is missing, or [IllegalStateException] if it isn't pending, its party is full, or [uid] ever
 *   joined it.
 */
fun SandboxWorld.joinParty(reservationId: String, uid: String): Result<Unit> {
  val time = now()
  return write { world ->
    val reservation = world.reservation(reservationId)
    check(reservation.status == ReservationStatus.PENDING) {
      "Nobody can join the ${reservation.status} reservation $reservationId"
    }
    check(world.member(reservationId, uid) == null) {
      "$uid already has a membership in $reservationId"
    }
    check(
        world.joinedCount(reservationId) < world.requireQuest(reservation.questId).partyCapacity
    ) {
      "The party of $reservationId is full"
    }
    // Only the creator joins at the booking's own time, so a join in the same millisecond is later
    val joinedAt = maxOf(time, reservation.createdAt + 1)
    world.copy(members = world.members + joinedMember(reservationId, uid, joinedAt))
  }
}

/**
 * [uid] leaves the party of the booking [reservationId]; their membership is kept, as withdrawn.
 *
 * @return Success, or a failure: [NoSuchElementException] if there is no such booking or
 *   membership, or [IllegalStateException] if [uid] already left or made the booking, which they
 *   cancel instead, the booking is over, or its party sent a proof.
 */
fun SandboxWorld.leaveParty(reservationId: String, uid: String): Result<Unit> {
  val time = now()
  return write { world ->
    val reservation = world.reservation(reservationId)
    val member =
        world.member(reservationId, uid)
            ?: throw NoSuchElementException("$uid has no membership in $reservationId")
    check(canTransition(member.status, PartyMemberStatus.WITHDRAWN)) {
      "$uid already withdrew from $reservationId"
    }
    check(!member.createdParty(reservation)) {
      "$uid created $reservationId and can only cancel it"
    }
    check(reservation.status.isActive) {
      "Nobody can leave the ${reservation.status} reservation $reservationId"
    }
    world.requireNoProof(reservationId)
    val left = member.copy(status = PartyMemberStatus.WITHDRAWN, updatedAt = time)
    world.copy(members = world.members.replace({ it == member }) { left })
  }
}

/** The booking [id], or a [NoSuchElementException] if there is none. */
internal fun SandboxSnapshot.reservation(id: String): Reservation =
    reservations.find { it.id == id } ?: throw NoSuchElementException("No reservation with id $id")

/** [uid]'s membership in the party of [reservationId], withdrawn or not, or null for none. */
internal fun SandboxSnapshot.member(reservationId: String, uid: String): PartyMember? =
    members.find {
      it.reservationId == reservationId && it.uid == uid
    }

/** How many explorers are in the party of [reservationId] now. */
internal fun SandboxSnapshot.joinedCount(reservationId: String): Int = members.count {
  it.reservationId == reservationId && it.isJoined
}

/** The quest [id], or a [NoSuchElementException] if there is none. */
internal fun SandboxSnapshot.requireQuest(id: String): Quest =
    quests.find { it.id == id } ?: throw NoSuchElementException("No quest with id $id")

/** Refuses a party that sent a proof, pending or answered, to cancel or lose a member. */
private fun SandboxSnapshot.requireNoProof(reservationId: String) =
    check(completions.none { it.reservationId == reservationId }) {
      "The party of $reservationId already sent its proof"
    }

private fun joinedMember(reservationId: String, uid: String, time: Long) =
    PartyMember(reservationId, uid, PartyMemberStatus.JOINED, joinedAt = time, updatedAt = time)

/**
 * The first half of every party code of a tutorial, so whoever sees one knows it's for practice.
 */
private const val PRACTICE_CODE_START = "TRY"

/**
 * The first practice code no booking has, e.g. "TRY222", then "TRY223". Counted rather than random,
 * so a tutorial plays the same way each time.
 */
private fun SandboxSnapshot.freePartyCode(): String {
  val taken = reservations.mapNotNull { it.partyCode }.toSet()
  return generateSequence(0) { it + 1 }.map(::practiceCode).first { it !in taken }
}

/** The practice code numbered [number], written in the characters of [PARTY_CODE_ALPHABET]. */
private fun practiceCode(number: Int): String {
  var rest = number
  val end =
      CharArray(PARTY_CODE_HALF) {
        PARTY_CODE_ALPHABET[rest % PARTY_CODE_ALPHABET.length].also {
          rest /= PARTY_CODE_ALPHABET.length
        }
      }
  return PRACTICE_CODE_START + end.reversed().joinToString("")
}
