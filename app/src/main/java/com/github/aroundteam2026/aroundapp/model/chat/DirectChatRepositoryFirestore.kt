// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.confirmWithin
import com.github.aroundteam2026.aroundapp.model.required
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * [DirectChatRepository] backed by the Firestore `direct_chats` collection, each chat's messages in
 * its `direct_messages` subcollection (see `docs/firestore-schema.md`).
 *
 * Queries filter on one field and sort in the app, so they need no composite index; TTL policies on
 * `closesAt` delete closed chats and messages, keeping results small. Malformed documents are
 * logged and skipped. Flows fail with the Firestore exception if the backend stops their listener.
 *
 * @param db Firestore client to read from and write to.
 * @param confirmTimeoutMs How long [send] waits for the server, in milliseconds, before it returns
 *   [WriteConfirmation.QUEUED].
 * @param now Clock for `closesAt` and for telling whether a chat is open, in epoch milliseconds.
 *   Near `closesAt` the rules decide instead, by the server's clock.
 */
class DirectChatRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val confirmTimeoutMs: Long = CONFIRM_TIMEOUT_MS,
    private val now: () -> Long = System::currentTimeMillis,
) : DirectChatRepository {
  private val chats
    get() = db.collection(DIRECT_CHATS)

  /**
   * Reads the chat and, unless it is open, writes it anew in one transaction, so two explorers
   * starting it at once get the same chat. `createdAt` is the server's time, as the rules require.
   *
   * Within [CLOCK_TOLERANCE_MS] of `closesAt` the phone's clock can't tell whether the chat closed,
   * so it tries to reopen it and the rules decide by the server's: a refusal means it is still
   * open.
   */
  override suspend fun startChat(myUid: String, otherUid: String): Result<String> = attempt {
    val id = directChatId(myUid, otherUid)
    val document = chats.document(id)
    var reopening = false
    try {
      db.runTransaction { transaction ->
            val chat = transaction.get(document).toChat()
            if (chat == null || now() >= chat.closesAt - CLOCK_TOLERANCE_MS) {
              // Only inside the window: further past closesAt, a refusal is a real failure
              reopening = chat != null && now() < chat.closesAt + CLOCK_TOLERANCE_MS
              transaction.set(
                  document,
                  mapOf(
                      MEMBER_UIDS to listOf(myUid, otherUid).sorted(),
                      CREATED_AT to FieldValue.serverTimestamp(),
                      CLOSES_AT to (now() + CHAT_DURATION.inWholeMilliseconds).toTimestamp(),
                  ),
              )
            }
          }
          .await()
    } catch (e: FirebaseFirestoreException) {
      if (!reopening || e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
    }
    id
  }

  override fun observeChat(chatId: String): Flow<DirectChat?> =
      chats.document(chatId).snapshots().map { it.toChat() }.distinctUntilChanged()

  /**
   * Queries the messages that carry the chat's `closesAt`, and queries again when it reopens. A
   * missing chat isn't queried: the rules refuse reading the messages of a deleted chat.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeMessages(chatId: String): Flow<List<ChatMessage>> =
      observeChat(chatId)
          .map { it?.closesAt }
          .distinctUntilChanged()
          .flatMapLatest { closesAt ->
            if (closesAt == null) {
              flowOf(emptyList())
            } else {
              messagesOf(chatId)
                  .whereEqualTo(CLOSES_AT, closesAt.toTimestamp())
                  .snapshots(MetadataChanges.INCLUDE)
                  .map { snapshot ->
                    snapshot.documents.mapNotNull { it.toMessage() }.sortedBy { it.sentAt }
                  }
            }
          }
          .distinctUntilChanged()

  /**
   * Reads the chat (from cache when offline) and copies its `closesAt` into the message, so
   * [observeMessages] skips earlier openings' messages and a TTL policy deletes the message, as the
   * chat's own never reaches its subcollection.
   *
   * Fails before any write with [IllegalArgumentException] for an invalid text or a non-member,
   * [NoSuchElementException] for a missing chat and [IllegalStateException] for one closed over
   * [CLOCK_TOLERANCE_MS] ago. Closer to `closesAt` the rules decide by the server's clock, and fail
   * a message sent too late with [IllegalStateException] too, if they answer within
   * [confirmTimeoutMs].
   */
  override suspend fun send(
      chatId: String,
      senderUid: String,
      text: String,
  ): Result<WriteConfirmation> = attempt {
    require(isValidMessageText(text)) {
      "A message is not blank and at most $MAX_MESSAGE_LENGTH characters"
    }
    val chat =
        chats.document(chatId).get().await().toChat()
            ?: throw NoSuchElementException("No chat $chatId")
    require(senderUid in chat.memberUids) { "$senderUid isn't a member of chat $chatId" }
    check(now() < chat.closesAt + CLOCK_TOLERANCE_MS) { "Chat $chatId is closed" }
    val document = messagesOf(chatId).document()
    try {
      document
          .set(
              mapOf(
                  SENDER_UID to senderUid,
                  TEXT to text,
                  SENT_AT to FieldValue.serverTimestamp(),
                  CLOSES_AT to chat.closesAt.toTimestamp(),
              )
          )
          .confirmWithin(confirmTimeoutMs, TAG, "message ${document.path}")
    } catch (e: FirebaseFirestoreException) {
      if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
      throw IllegalStateException("Chat $chatId is closed", e)
    }
  }

  /** Queries the chats [uid] is a member of, and keeps those open at [now], newest first. */
  override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
      chats
          .whereArrayContains(MEMBER_UIDS, uid)
          .snapshots()
          .map { snapshot ->
            val time = now()
            snapshot.documents
                .mapNotNull { it.toChat() }
                .filter { it.isOpenAt(time) }
                .sortedByDescending { it.createdAt }
          }
          .distinctUntilChanged()

  private fun messagesOf(chatId: String) = chats.document(chatId).collection(DIRECT_MESSAGES)

  /** Runs [block], returning what it throws as a failure, except a cancellation. */
  private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
      try {
        Result.success(block())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  private fun DocumentSnapshot.toChat(): DirectChat? = mapOrSkip {
    DirectChat(
        id = id,
        memberUids = required(MEMBER_UIDS) { get(it) as? List<*> }.map { it as String },
        createdAt = time(CREATED_AT),
        closesAt = time(CLOSES_AT),
    )
  }

  private fun DocumentSnapshot.toMessage(): ChatMessage? = mapOrSkip {
    ChatMessage(
        id = id,
        senderUid = required(SENDER_UID) { getString(it) },
        text = required(TEXT) { getString(it) },
        sentAt = time(SENT_AT),
        pendingWrite = metadata.hasPendingWrites(),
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

  private fun Long.toTimestamp() = Timestamp(Date(this))

  private companion object {
    const val TAG = "DirectChatRepositoryFirestore"

    /** Long enough for the server to answer on a slow connection, short for a waiting explorer. */
    const val CONFIRM_TIMEOUT_MS = 5_000L

    /**
     * How far a phone's clock may be from the server's, in milliseconds: the rules let a chat's
     * `closesAt`, set by the phone's clock, be 5 minutes off.
     */
    const val CLOCK_TOLERANCE_MS = 5 * 60_000L

    const val DIRECT_CHATS = "direct_chats"
    const val DIRECT_MESSAGES = "direct_messages"

    const val MEMBER_UIDS = "memberUids"
    const val CREATED_AT = "createdAt"
    const val CLOSES_AT = "closesAt"
    const val SENDER_UID = "senderUid"
    const val TEXT = "text"
    const val SENT_AT = "sentAt"
  }
}
