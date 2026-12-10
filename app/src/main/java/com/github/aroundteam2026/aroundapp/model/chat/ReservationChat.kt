// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** How long a reservation's chat stays open after the venue approves it. Then it is read-only. */
val RESERVATION_CHAT_DURATION: Duration = 24.hours

/**
 * A message in the chat between a reservation's party and its venue. Messages are never edited or
 * deleted.
 *
 * @property id The message's id.
 * @property senderUid The sender: a member of the party, or the venue's owner.
 * @property senderRole [Role.VENUE] exactly when [senderUid] is the reservation's venue.
 * @property text Not blank, at most [MAX_MESSAGE_LENGTH] characters.
 * @property sentAt When it was sent, in epoch milliseconds. The server sets it; until the server
 *   has the message, it is the phone's time.
 * @property pendingWrite True while the server doesn't have the message yet, e.g. when it was sent
 *   offline.
 */
data class ReservationChatMessage(
    val id: String,
    val senderUid: String,
    val senderRole: Role,
    val text: String,
    val sentAt: Long,
    val pendingWrite: Boolean = false,
)

/**
 * A reservation's chat as the venue's list of chats shows it. A chat without messages has none.
 *
 * @property reservationId The reservation's id, which is also the chat's.
 * @property venueId The reservation's venue.
 * @property lastMessageText The latest message's text.
 * @property lastSenderUid The latest message's sender.
 * @property lastMessageAt When the latest message was sent, in epoch milliseconds.
 * @property closesAt When the chat closes, in epoch milliseconds: see [chatClosesAt]. The time of
 *   the cancellation once the reservation is cancelled.
 */
data class ReservationChatSummary(
    val reservationId: String,
    val venueId: String,
    val lastMessageText: String,
    val lastSenderUid: String,
    val lastMessageAt: Long,
    val closesAt: Long,
)

/** Whether the chat is still open at [now], in epoch milliseconds. */
fun ReservationChatSummary.isOpenAt(now: Long): Boolean = now < closesAt

/**
 * When the chat of this reservation closes, in epoch milliseconds: [RESERVATION_CHAT_DURATION]
 * after its approval. Null if it has no [Reservation.approvedAt], so its chat never opened.
 */
val Reservation.chatClosesAt: Long?
  get() = approvedAt?.plus(RESERVATION_CHAT_DURATION.inWholeMilliseconds)

/**
 * When the chat of this reservation closes while it is approved, as [chatClosesAt] tells, or null
 * if it isn't approved, so it has no open chat.
 */
val Reservation.approvedChatClosesAt: Long?
  get() = chatClosesAt.takeIf { status == ReservationStatus.APPROVED }

/**
 * Whether a chat that closes at [closesAt], in epoch milliseconds, is open at [now]: the one rule
 * for whether a reservation's chat is open, for screens that only keep its closing time. A null
 * [closesAt], for a chat that never opened, is closed.
 */
fun isChatOpenAt(closesAt: Long?, now: Long): Boolean = closesAt != null && now < closesAt

/**
 * Whether the chat of this reservation is open at [now], in epoch milliseconds: the reservation is
 * approved and [chatClosesAt] hasn't passed.
 */
fun Reservation.isChatOpenAt(now: Long): Boolean = isChatOpenAt(approvedChatClosesAt, now)
