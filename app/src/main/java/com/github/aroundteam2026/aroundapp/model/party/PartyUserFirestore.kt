// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.required
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

/**
 * How memberships are stored in the Firestore `party_user` collection. Shared by
 * [PartyRepositoryFirestore] and the reservation repository, which creates the creator's membership
 * in the same batch as the reservation, so both write and read the same document.
 *
 * Each reservation also stores its number of [PartyMemberStatus.JOINED] members in [JOINED_COUNT],
 * since the rules can't count documents: every write that adds or withdraws a membership moves it
 * in the same batch or transaction, and the rules cap it at the [partyCapacity] of the
 * reservation's quest.
 */
internal object PartyUserFirestore {
  /** The collection of memberships, each under its [partyMemberId]. */
  const val COLLECTION = "party_user"

  /** Field: the id of the reservation whose party it is, which a party's query filters on. */
  const val RESERVATION_ID = "reservationId"

  /** Field: the member's uid. */
  const val UID = "uid"

  /** Field: the name of the member's [PartyMemberStatus]. */
  const val STATUS = "status"

  /** Field: when the member joined, as a Firestore timestamp. */
  const val JOINED_AT = "joinedAt"

  /** Field: when the status last changed, as a Firestore timestamp; [JOINED_AT] until then. */
  const val UPDATED_AT = "updatedAt"

  /** The collection of the reservations, which hold [JOINED_COUNT]. */
  const val RESERVATIONS = "reservations"

  /** Field of a reservation: how many members of its party are [PartyMemberStatus.JOINED]. */
  const val JOINED_COUNT = "joinedCount"

  private const val TAG = "PartyUserFirestore"

  /**
   * The fields of [uid]'s new [PartyMemberStatus.JOINED] membership in the party of
   * [reservationId], joined at [time]. It is stored under [partyMemberId].
   */
  fun joinedMembership(reservationId: String, uid: String, time: Timestamp): Map<String, Any> =
      mapOf(
          RESERVATION_ID to reservationId,
          UID to uid,
          STATUS to PartyMemberStatus.JOINED.name,
          JOINED_AT to time,
          UPDATED_AT to time,
      )

  /** Maps [document] to a [PartyMember], or returns null if it is missing or malformed. */
  fun toPartyMember(document: DocumentSnapshot): PartyMember? {
    if (!document.exists()) return null
    return try {
      PartyMember(
          reservationId = document.required(RESERVATION_ID) { getString(it) },
          uid = document.required(UID) { getString(it) },
          status = PartyMemberStatus.valueOf(document.required(STATUS) { getString(it) }),
          joinedAt = document.required(JOINED_AT) { getTimestamp(it) }.toDate().time,
          updatedAt = document.required(UPDATED_AT) { getTimestamp(it) }.toDate().time,
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed membership document ${document.id}", e)
      null
    }
  }
}
