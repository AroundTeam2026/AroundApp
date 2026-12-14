// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [DirectChatRepository] for tests.
 *
 * Like the real one, it keeps one chat per pair, reopens a closed chat, and refuses what the rules
 * refuse: a closed chat, a sender who isn't a member, an invalid text. It doesn't check that both
 * members are explorers. A message queued offline is refused, as the rules do, if its chat has
 * closed by the time the phone is back online (#915). Not thread-safe; use one instance per test.
 *
 * @param now Clock for the chats' times and `sentAt`, in epoch milliseconds.
 */
class FakeDirectChatRepository(private val now: () -> Long = System::currentTimeMillis) :
    DirectChatRepository {
  /** While non-null, [startChat] and [send] fail with it and change nothing. */
  var forcedFailure: Throwable? = null

  /**
   * While non-null, going back online refuses every pending message with it, as the rules would for
   * a reason the phone couldn't see, e.g. its clock running behind the server's (#956).
   */
  var refusalOnReconnect: Throwable? = null

  /**
   * Whether the phone is offline. Then [startChat] fails, and [send] returns
   * [WriteConfirmation.QUEUED] with a pending message. Going back online confirms those messages,
   * except those whose chat closed meanwhile: they are removed and their `onRefusedLater` called.
   */
  var offline = false
    set(value) {
      field = value
      if (!value) reconnect()
    }

  /**
   * A message with the `closesAt` of the chat it was sent in, as Firestore stores it, and what to
   * call if the server refuses it while it is pending.
   */
  private data class StoredMessage(
      val message: ChatMessage,
      val closesAt: Long,
      val onRefusedLater: (Throwable) -> Unit = {},
  )

  private val chats = MutableStateFlow<Map<String, DirectChat>>(emptyMap())
  private val messages = MutableStateFlow<Map<String, List<StoredMessage>>>(emptyMap())
  private var nextMessageId = 0

  override suspend fun startChat(myUid: String, otherUid: String): Result<String> {
    forcedFailure?.let {
      return Result.failure(it)
    }
    if (offline) {
      return Result.failure(IllegalStateException("Starting a chat needs a connection"))
    }
    val id = runCatching {
      directChatId(myUid, otherUid)
    }
        .getOrElse {
          return Result.failure(it)
        }
    val time = now()
    if (chats.value[id]?.isOpenAt(time) != true) {
      val chat =
          DirectChat(
              id = id,
              memberUids = listOf(myUid, otherUid).sorted(),
              createdAt = time,
              closesAt = time + CHAT_DURATION.inWholeMilliseconds,
          )
      chats.update { it + (id to chat) }
    }
    return Result.success(id)
  }

  override fun observeChat(chatId: String): Flow<DirectChat?> =
      chats.map { it[chatId] }.distinctUntilChanged()

  override fun observeMessages(chatId: String): Flow<List<ChatMessage>> =
      combine(chats, messages) { allChats, allMessages ->
            val chat = allChats[chatId] ?: return@combine emptyList()
            allMessages[chatId]
                .orEmpty()
                .filter { it.closesAt == chat.closesAt }
                .map { it.message }
                .sortedBy { it.sentAt }
          }
          .distinctUntilChanged()

  override suspend fun send(
      chatId: String,
      senderUid: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit,
  ): Result<WriteConfirmation> {
    forcedFailure?.let {
      return Result.failure(it)
    }
    val chat =
        chats.value[chatId] ?: return Result.failure(NoSuchElementException("No chat $chatId"))
    val time = now()
    val error =
        when {
          !chat.isOpenAt(time) -> IllegalStateException("Chat $chatId is closed")
          senderUid !in chat.memberUids ->
              IllegalArgumentException("$senderUid isn't a member of chat $chatId")
          !isValidMessageText(text) ->
              IllegalArgumentException(
                  "A message is not blank and at most $MAX_MESSAGE_LENGTH characters"
              )
          else -> null
        }
    if (error != null) {
      return Result.failure(error)
    }
    val message =
        ChatMessage(
            id = "m${nextMessageId++}",
            senderUid = senderUid,
            text = text,
            sentAt = time,
            pendingWrite = offline,
        )
    messages.update {
      it + (chatId to it[chatId].orEmpty() + StoredMessage(message, chat.closesAt, onRefusedLater))
    }
    return Result.success(if (offline) WriteConfirmation.QUEUED else WriteConfirmation.CONFIRMED)
  }

  /**
   * Sends the pending messages, as Firestore does on reconnecting: the rules accept those whose
   * chat is still open at [now] and refuse the others, which leave the chat.
   */
  private fun reconnect() {
    val time = now()
    val refused = mutableListOf<StoredMessage>()
    messages.update { all ->
      all.mapValues { (_, list) ->
        list.mapNotNull { stored ->
          when {
            !stored.message.pendingWrite -> stored
            refusalOnReconnect == null && time < stored.closesAt ->
                stored.copy(message = stored.message.copy(pendingWrite = false))
            else -> {
              refused += stored
              null
            }
          }
        }
      }
    }
    refused.forEach {
      it.onRefusedLater(
          refusalOnReconnect
              ?: IllegalStateException("Chat closed before message ${it.message.id} was sent")
      )
    }
  }

  /** Filters at [now] each time the chats change. */
  override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
      chats
          .map { all ->
            val time = now()
            all.values
                .filter { uid in it.memberUids && it.isOpenAt(time) }
                .sortedByDescending { it.createdAt }
          }
          .distinctUntilChanged()
}
