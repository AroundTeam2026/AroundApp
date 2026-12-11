// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.chat.isMessageTooLong
import com.github.aroundteam2026.aroundapp.model.chat.isValidMessageText
import kotlin.time.Duration

/** Whether the chat could be read. */
enum class ChatStatus {
  /** The chat and its messages are being read. */
  LOADING,
  /** The chat was read; it may be closed. */
  LOADED,
  /** Reading the chat failed, or nobody is signed in: the screen offers to try again. */
  FAILED,
}

/**
 * A message as the chat screen shows it.
 *
 * @property id The message's id, which keys its row.
 * @property text What the message says.
 * @property sentAt When it was sent, in epoch milliseconds.
 * @property mine Whether the signed-in explorer sent it.
 * @property pending Whether it is waiting to send: the server doesn't have it yet, e.g. offline.
 * @property notSent Whether the server refused it after it waited to send, e.g. as the chat closed
 *   meanwhile (#915). Only this phone still shows it; the other explorer never got it.
 */
data class ChatMessageItem(
    val id: String,
    val text: String,
    val sentAt: Long,
    val mine: Boolean,
    val pending: Boolean,
    val notSent: Boolean = false,
)

/**
 * What the chat screen shows.
 *
 * @property status Whether the chat could be read.
 * @property messages The messages, oldest first.
 * @property otherName The other explorer's name, or null until read or if their profile is gone.
 * @property otherPicture The other explorer's picture, or null until downloaded or without one.
 * @property timeLeft How long the chat stays open, refreshed every minute; zero once closed.
 * @property closesAt When the chat closes, or closed, in epoch milliseconds; null until it is read
 *   or once it no longer exists.
 * @property closed Whether the chat is read-only: its time is up, or it no longer exists.
 * @property input The message being written.
 * @property sendFailed Whether the last send failed. Its text is back in [input] to send again.
 */
data class ChatUiState(
    val status: ChatStatus = ChatStatus.LOADING,
    val messages: List<ChatMessageItem> = emptyList(),
    val otherName: String? = null,
    val otherPicture: ImageBitmap? = null,
    val timeLeft: Duration = Duration.ZERO,
    val closesAt: Long? = null,
    val closed: Boolean = false,
    val input: String = "",
    val sendFailed: Boolean = false,
) {
  /** Whether [input] can be sent now: the chat is open and the text is valid once trimmed. */
  val canSend: Boolean
    get() = status == ChatStatus.LOADED && !closed && isValidMessageText(input.trim())

  /** Whether [input] is too long to send once trimmed: the composer then gives the limit. */
  val inputTooLong: Boolean
    get() = isMessageTooLong(input.trim())
}
