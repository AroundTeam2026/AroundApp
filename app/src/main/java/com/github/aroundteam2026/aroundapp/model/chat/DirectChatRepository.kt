// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.Flow

/** Chats between two explorers, and their messages. */
interface DirectChatRepository {
  /**
   * The open chat between the two explorers, or a new one. Returns its id.
   *
   * There is one chat per pair, under [directChatId]: if it is closed, it reopens with new times
   * and no messages. This needs the server, so it fails offline. It also fails if both uids are the
   * same.
   */
  suspend fun startChat(myUid: String, otherUid: String): Result<String>

  /** Emits the chat, and again when it changes; null if it doesn't exist. */
  fun observeChat(chatId: String): Flow<DirectChat?>

  /**
   * Emits the messages of the chat, oldest first, and again when one arrives. Only the messages
   * sent since the chat last opened; none if it doesn't exist.
   */
  fun observeMessages(chatId: String): Flow<List<ChatMessage>>

  /**
   * Sends [text] as [senderUid]. Offline it returns [WriteConfirmation.QUEUED], and the message has
   * [ChatMessage.pendingWrite] until the server has it.
   *
   * Fails if the chat doesn't exist or is closed, if [senderUid] isn't a member, or if the text
   * isn't valid (see [isValidMessageText]).
   */
  suspend fun send(chatId: String, senderUid: String, text: String): Result<WriteConfirmation>

  /**
   * Emits the open chats of [uid], newest first, and again when that list changes.
   *
   * A chat that closes while this is watched may stay in the list: the caller checks
   * [DirectChat.isOpenAt].
   */
  fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>>
}
