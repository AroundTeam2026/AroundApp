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
 * [DirectChatRepository] backed by the Firestore `direct_chats` collection, with each chat's
 * messages in its `direct_messages` subcollection, as `docs/firestore-schema.md` describes.
 *
 * Every query filters on a single field and sorts in the app, so none needs a composite index: a
 * TTL policy on `closesAt` deletes closed chats and their messages, which keeps the results small.
 * Documents that can't be mapped are logged and skipped. The flows end with the Firestore exception
 * if the backend stops their listener, e.g. when the rules refuse it.
 *
 * @param db Firestore client to read from and write to.
 * @param confirmTimeoutMs How long [send] waits for the server, in milliseconds, before it returns
 *   [WriteConfirmation.QUEUED] with the message still queued.
 * @param now Clock for `closesAt` and for telling whether a chat is open, in epoch milliseconds.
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
   */
  override suspend fun startChat(myUid: String, otherUid: String): Result<String> = attempt {
    val id = directChatId(myUid, otherUid)
    val document = chats.document(id)
    db.runTransaction { transaction ->
          if (transaction.get(document).toChat()?.isOpenAt(now()) != true) {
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
   * Reads the chat, from the device's cache when offline, to check it and copy its `closesAt` into
   * the message, then writes the message with the server's time as `sentAt`. The copy lets
   * [observeMessages] leave out the messages of an earlier opening, and lets the TTL policy delete
   * the message with its chat, since one on the chat never reaches its subcollection. Fails with
   * [IllegalArgumentException] for an invalid text or a sender who isn't a member,
   * [NoSuchElementException] for a missing chat and [IllegalStateException] for a closed one,
   * before any write.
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
    check(chat.isOpenAt(now())) { "Chat $chatId is closed" }
    val document = messagesOf(chatId).document()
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
