// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import com.github.aroundteam2026.aroundapp.model.reservation.Reservation

/**
 * An explorer's membership in the party of one reservation. A withdrawal keeps the membership, so
 * the party's history stays: memberships are never deleted.
 *
 * @property reservationId Id of the reservation whose party this is.
 * @property uid Uid of the explorer.
 * @property status Whether the explorer is still in the party; see [canTransition].
 * @property joinedAt When the explorer joined, in epoch milliseconds.
 * @property updatedAt When the status last changed, in epoch milliseconds; [joinedAt] until then.
 * @property pendingWrite Whether this device wrote the membership and the server hasn't confirmed
 *   it yet, e.g. a join made offline. Only [PartyRepository.observeMembership] tells; other reads
 *   leave it false.
 */
data class PartyMember(
    val reservationId: String,
    val uid: String,
    val status: PartyMemberStatus,
    val joinedAt: Long,
    val updatedAt: Long,
    val pendingWrite: Boolean = false,
)

/** The most explorers a party holds at once: more can't join it while it has that many. */
const val MAX_PARTY_SIZE = 10

/** Whether an explorer is in a reservation's party. */
enum class PartyMemberStatus {
  /** In the party. */
  JOINED,
  /** Left the party. Final: an explorer who withdrew can't join that reservation again. */
  WITHDRAWN,
}

/** Whether this member is still in the party. */
val PartyMember.isJoined: Boolean
  get() = status == PartyMemberStatus.JOINED

/** Whether a membership may change from [from] to [to]: a member can only withdraw. */
fun canTransition(from: PartyMemberStatus, to: PartyMemberStatus): Boolean =
    from == PartyMemberStatus.JOINED && to == PartyMemberStatus.WITHDRAWN

/**
 * Whether this membership is that of the explorer who created [reservation]: theirs is written with
 * the reservation, so it joined at its `createdAt`, which no later join can. There is no creator
 * field; the rules tell the creator the same way. Every member of a reservation made before parties
 * counts as its creator.
 */
fun PartyMember.createdParty(reservation: Reservation): Boolean =
    reservationId == reservation.id && joinedAt == reservation.createdAt

/**
 * These members of [reservation]'s party, its creator first ([createdParty]), then in the order
 * they joined; ties go to the smallest uid, so the order is stable. Without [reservation], none of
 * them counts as its creator.
 */
fun List<PartyMember>.creatorFirst(reservation: Reservation?): List<PartyMember> =
    sortedWith(
        compareBy<PartyMember> { reservation == null || !it.createdParty(reservation) }
            .thenBy { it.joinedAt }
            .thenBy { it.uid }
    )

/**
 * The id of [uid]'s membership in the party of [reservationId]. Built from both, so the rules can
 * find a membership with one read and an explorer can't join a party twice.
 */
fun partyMemberId(reservationId: String, uid: String) = "${reservationId}_$uid"

/**
 * Whether [explorerUid] leaves the party of each of the [reservations] rather than cancelling it,
 * by reservation id: true when they joined someone else's party, false when they created it, as
 * their memberships in [parties] tell. A reservation whose party doesn't list them as joined isn't
 * in it, since then neither is known to be safe: cancelling would end it for everyone.
 */
fun leavesPartiesOf(
    reservations: List<Reservation>,
    parties: Map<String, List<PartyMember>>,
    explorerUid: String,
): Map<String, Boolean> =
    reservations
        .mapNotNull { reservation ->
          parties[reservation.id]
              .orEmpty()
              .find { it.uid == explorerUid && it.isJoined }
              ?.let { reservation.id to !it.createdParty(reservation) }
        }
        .toMap()
