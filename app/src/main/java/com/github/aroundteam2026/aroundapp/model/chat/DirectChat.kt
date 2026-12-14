// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** The longest message text, in characters. The rules refuse a longer one. */
const val MAX_MESSAGE_LENGTH = 1000

/** How long a chat stays open after it starts. Then it is read-only. */
val CHAT_DURATION: Duration = 24.hours

/**
 * A chat between two explorers, open for [CHAT_DURATION] after [createdAt]. Each pair has one chat;
 * starting it again once closed reopens it with new times and no messages.
 *
 * @property id The chat's id: [directChatId] of its two members.
 * @property memberUids The two explorers, sorted.
 * @property createdAt When the chat started or last reopened, in epoch milliseconds.
 * @property closesAt When the chat closes, in epoch milliseconds: [CHAT_DURATION] after
 *   [createdAt], by the clock of the phone that started or last reopened it, which the rules let be
 *   5 minutes off.
 */
data class DirectChat(
    val id: String,
    val memberUids: List<String>,
    val createdAt: Long,
    val closesAt: Long,
)

/**
 * A message in a chat. Messages are never edited; they are deleted only after their chat closes.
 *
 * @property id The message's id.
 * @property senderUid The explorer who sent it.
 * @property text Not blank, at most [MAX_MESSAGE_LENGTH] characters.
 * @property sentAt When it was sent, in epoch milliseconds: the server's time, or the phone's until
 *   the server has the message.
 * @property pendingWrite True until the server has the message, e.g. when it was sent offline.
 */
data class ChatMessage(
    val id: String,
    val senderUid: String,
    val text: String,
    val sentAt: Long,
    val pendingWrite: Boolean = false,
)

/**
 * The id of the chat between [uidA] and [uidB], the same in either order.
 *
 * @throws IllegalArgumentException If both uids are the same.
 */
fun directChatId(uidA: String, uidB: String): String {
  require(uidA != uidB) { "A chat needs two different explorers" }
  return listOf(uidA, uidB).sorted().joinToString("_")
}

/**
 * The other explorer of the chat [chatId], read from the id itself (see [directChatId]), so it is
 * known even once the chat is deleted. Null if [uid] isn't in [chatId].
 */
fun otherMemberOfDirectChatId(chatId: String, uid: String): String? =
    chatId.removePrefix("${uid}_").takeIf { it != chatId }
        ?: chatId.removeSuffix("_$uid").takeIf { it != chatId }

/** Whether the chat is still open at [now], in epoch milliseconds. */
fun DirectChat.isOpenAt(now: Long): Boolean = now < closesAt

/**
 * The member of this chat who isn't [uid].
 *
 * @throws IllegalArgumentException If [uid] isn't a member.
 */
fun DirectChat.otherMemberOf(uid: String): String {
  require(uid in memberUids) { "$uid isn't a member of chat $id" }
  return memberUids.first { it != uid }
}

/** Whether [text] can be sent: not blank and at most [MAX_MESSAGE_LENGTH] characters. */
fun isValidMessageText(text: String): Boolean = text.isNotBlank() && !isMessageTooLong(text)

/** Whether [text] is over [MAX_MESSAGE_LENGTH] characters, so it can't be sent. */
fun isMessageTooLong(text: String): Boolean = text.length > MAX_MESSAGE_LENGTH
