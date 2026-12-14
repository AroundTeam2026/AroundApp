// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.Flow

/** Chats between two explorers, and their messages. */
interface DirectChatRepository {
  /**
   * Returns the id of the open chat between the two explorers, opening or reopening it if needed.
   *
   * A reopened chat gets new times and no messages. Fails offline, or if both uids are the same.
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
   * Sends [text] as [senderUid]; offline it returns [WriteConfirmation.QUEUED] and the message has
   * [ChatMessage.pendingWrite] until the server has it. Fails if the chat is missing or closed,
   * [senderUid] isn't a member, or the text fails [isValidMessageText].
   *
   * @param onRefusedLater Called if the server refuses a [WriteConfirmation.QUEUED] message once
   *   the phone reconnects, e.g. as the chat closed meanwhile (#915). The message then leaves
   *   [observeMessages].
   */
  suspend fun send(
      chatId: String,
      senderUid: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit = {},
  ): Result<WriteConfirmation>

  /**
   * Emits the open chats of [uid], newest first, and again when that list changes. A chat that
   * closes while watched may stay listed, so callers check [DirectChat.isOpenAt].
   */
  fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>>
}
