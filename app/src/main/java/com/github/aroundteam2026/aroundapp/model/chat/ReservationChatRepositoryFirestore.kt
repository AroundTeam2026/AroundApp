// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.confirmWithin
import com.github.aroundteam2026.aroundapp.model.required
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import java.util.Date
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * [ReservationChatRepository] backed by the Firestore `chats` collection, each chat's messages in
 * its `messages` subcollection (see `docs/firestore-schema.md`). The `chats` documents are the
 * summaries a Cloud Function writes; the app only reads them.
 *
 * Malformed documents are logged and skipped. Flows fail with the Firestore exception if the
 * backend stops their listener.
 *
 * @param db Firestore client to read from and write to; [send] sends as the user signed in on its
 *   app.
 * @param confirmTimeoutMs How long [send] waits for the server, in milliseconds, before it returns
 *   [WriteConfirmation.QUEUED].
 * @param now Clock for telling whether a chat is open, in epoch milliseconds.
 */
class ReservationChatRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val confirmTimeoutMs: Long = CONFIRM_TIMEOUT_MS,
    private val now: () -> Long = System::currentTimeMillis,
) : ReservationChatRepository {
  private val chats
    get() = db.collection(CHATS)

  /** Listens with metadata changes, so a message's [ReservationChatMessage.pendingWrite] clears. */
  override fun observeMessages(reservationId: String): Flow<List<ReservationChatMessage>> =
      messagesOf(reservationId)
          .snapshots(MetadataChanges.INCLUDE)
          .map { snapshot ->
            snapshot.documents.mapNotNull { it.toMessage() }.sortedBy { it.sentAt }
          }
          .distinctUntilChanged()

  /**
   * Reads the reservation (from cache when offline) to check that its chat is open and to tell the
   * sender's role, then writes the message with the server's time as `sentAt`, as the rules
   * require.
   *
   * Fails before any write with [IllegalStateException] without a signed-in user or for a closed
   * chat, [IllegalArgumentException] for an invalid text and [NoSuchElementException] for a missing
   * reservation.
   */
  override suspend fun send(
      reservationId: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit,
  ): WriteConfirmation {
    val uid =
        FirebaseAuth.getInstance(db.app).currentUser?.uid
            ?: throw IllegalStateException("Sending a message needs a signed-in user")
    require(isValidMessageText(text)) {
      "A message is not blank and at most $MAX_MESSAGE_LENGTH characters"
    }
    val reservation = db.collection(RESERVATIONS).document(reservationId).get().await()
    if (!reservation.exists()) throw NoSuchElementException("No reservation $reservationId")
    check(reservation.isChatOpen()) { "The chat of $reservationId isn't open" }
    val role = if (uid == reservation.getString(VENUE_ID)) Role.VENUE else Role.EXPLORER
    val document = messagesOf(reservationId).document()
    return document
        .set(
            mapOf(
                SENDER_UID to uid,
                SENDER_ROLE to role.name,
                TEXT to text,
                SENT_AT to FieldValue.serverTimestamp(),
            )
        )
        .confirmWithin(confirmTimeoutMs, TAG, "message ${document.path}", onRefusedLater)
  }

  /**
   * Queries the venue's chats that close after now, ordered by `closesAt` as Firestore requires of
   * the range field, and sorts them by their latest message, newest first. The query needs the
   * composite index on `venueId` and `closesAt` in `firestore.indexes.json`.
   *
   * "Now" is fixed when the flow starts, so a chat that closes or is cancelled later stays in the
   * list until the flow is collected again: the caller drops the chats whose `closesAt` has passed,
   * with [ReservationChatSummary.isOpenAt].
   */
  override fun observeOpenChatsOf(venueId: String): Flow<List<ReservationChatSummary>> =
      chats
          .whereEqualTo(VENUE_ID, venueId)
          .whereGreaterThan(CLOSES_AT, Timestamp(Date(now())))
          .orderBy(CLOSES_AT)
          .snapshots()
          .map { snapshot ->
            snapshot.documents.mapNotNull { it.toSummary() }.sortedByDescending { it.lastMessageAt }
          }
          .distinctUntilChanged()

  private fun messagesOf(reservationId: String) = chats.document(reservationId).collection(MESSAGES)

  /**
   * Whether this reservation's chat is open at [now], as [isChatOpenAt] tells for a
   * [com.github.aroundteam2026.aroundapp.model.reservation.Reservation]: it is approved and less
   * than [RESERVATION_CHAT_DURATION] ago.
   */
  private fun DocumentSnapshot.isChatOpen(): Boolean {
    val approvedAt = getTimestamp(APPROVED_AT)?.toDate()?.time ?: return false
    return getString(STATUS) == ReservationStatus.APPROVED.name &&
        now() < approvedAt + RESERVATION_CHAT_DURATION.inWholeMilliseconds
  }

  private fun DocumentSnapshot.toMessage(): ReservationChatMessage? = mapOrSkip {
    ReservationChatMessage(
        id = id,
        senderUid = required(SENDER_UID) { getString(it) },
        senderRole = Role.valueOf(required(SENDER_ROLE) { getString(it) }),
        text = required(TEXT) { getString(it) },
        sentAt = time(SENT_AT),
        pendingWrite = metadata.hasPendingWrites(),
    )
  }

  private fun DocumentSnapshot.toSummary(): ReservationChatSummary? = mapOrSkip {
    ReservationChatSummary(
        reservationId = id,
        venueId = required(VENUE_ID) { getString(it) },
        lastMessageText = required(LAST_MESSAGE_TEXT) { getString(it) },
        lastSenderUid = required(LAST_SENDER_UID) { getString(it) },
        lastMessageAt = time(LAST_MESSAGE_AT),
        closesAt = time(CLOSES_AT),
    )
  }

  /** Maps this document with [map], or returns null if it is missing or malformed. */
  private fun <T> DocumentSnapshot.mapOrSkip(map: DocumentSnapshot.() -> T): T? {
    if (!exists()) return null
    return try {
      map()
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed document ${reference.path}", e)
      null
    }
  }

  /** The time in [field], in epoch milliseconds; a server time not yet set is estimated. */
  private fun DocumentSnapshot.time(field: String): Long =
      required(field) { getTimestamp(it, ServerTimestampBehavior.ESTIMATE) }.toDate().time

  private companion object {
    const val TAG = "ReservationChatRepositoryFirestore"

    /** Long enough for the server to answer on a slow connection, short for a waiting sender. */
    const val CONFIRM_TIMEOUT_MS = 5_000L

    const val CHATS = "chats"
    const val MESSAGES = "messages"
    const val RESERVATIONS = "reservations"

    const val VENUE_ID = "venueId"
    const val STATUS = "status"
    const val APPROVED_AT = "approvedAt"

    const val SENDER_UID = "senderUid"
    const val SENDER_ROLE = "senderRole"
    const val TEXT = "text"
    const val SENT_AT = "sentAt"

    const val LAST_MESSAGE_TEXT = "lastMessageText"
    const val LAST_SENDER_UID = "lastSenderUid"
    const val LAST_MESSAGE_AT = "lastMessageAt"
    const val CLOSES_AT = "closesAt"
  }
}
