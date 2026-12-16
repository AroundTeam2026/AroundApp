// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.chat.isMessageTooLong
import com.github.aroundteam2026.aroundapp.model.chat.isValidMessageText
import kotlin.time.Duration

/**
 * A message as the reservation chat's screen shows it.
 *
 * @property id The message's id, which keys its row.
 * @property text What the message says.
 * @property sentAt When it was sent, in epoch milliseconds.
 * @property mine Whether the signed-in user sent it.
 * @property fromVenue Whether the venue sent it, which the screen tags.
 * @property senderName The sender's name, or null until read or if it can't be.
 * @property senderPicture The sender's picture, or null until downloaded or without one.
 * @property pending Whether it is waiting to send: the server doesn't have it yet, e.g. offline.
 * @property notSent Whether the server refused it after it waited to send, e.g. as the chat closed
 *   meanwhile (#1036). Only this phone still shows it; nobody else got it.
 */
data class ReservationChatMessageItem(
    val id: String,
    val text: String,
    val sentAt: Long,
    val mine: Boolean,
    val fromVenue: Boolean,
    val senderName: String?,
    val senderPicture: ImageBitmap?,
    val pending: Boolean,
    val notSent: Boolean = false,
)

/**
 * What the screen of a reservation's chat shows, to a member of the party or to the venue.
 *
 * @property status Whether the chat could be read.
 * @property messages The messages, oldest first.
 * @property venueName The venue's name, or null until read or if it can't be.
 * @property timeLeft How long the chat stays open, refreshed every minute; zero once closed.
 * @property closesAt When the chat closes, or closed, in epoch milliseconds. Null until it is read,
 *   for a chat that never opened, and once the reservation isn't the user's. A cancelled
 *   reservation's chat closes before it.
 * @property closed Whether the chat is read-only: its time is up, or its reservation isn't approved
 *   or is no longer the user's.
 * @property forVenue Whether the venue is the one reading, which changes the intro line and the
 *   empty chat's invitation.
 * @property questTitle The title of the reservation's quest, for the venue's header; null for a
 *   member of the party, until read, or if it can't be.
 * @property leaderName The name of the party's leader, who made the reservation, or null if
 *   unknown.
 * @property partySize How many are in the party now.
 * @property slotStart When the party comes, in epoch milliseconds; null until the reservation is
 *   read or when it isn't the user's.
 * @property input The message being written.
 * @property sendFailed Whether the last send failed. Its text is back in [input] to send again.
 */
data class ReservationChatUiState(
    val status: ChatStatus = ChatStatus.LOADING,
    val messages: List<ReservationChatMessageItem> = emptyList(),
    val venueName: String? = null,
    val timeLeft: Duration = Duration.ZERO,
    val closesAt: Long? = null,
    val closed: Boolean = false,
    val forVenue: Boolean = false,
    val questTitle: String? = null,
    val leaderName: String? = null,
    val partySize: Int = 0,
    val slotStart: Long? = null,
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
