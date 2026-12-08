// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [ReservationChatRepository] for tests.
 *
 * Give it the reservations with [putReservation]. Like the rules, it refuses an invalid text and a
 * chat that isn't open. It doesn't check that the sender is in the party. Not thread-safe; use one
 * instance per test.
 *
 * @param currentUid The signed-in user, who sends the messages. Change it to send as someone else.
 * @param now Clock for `sentAt` and for which chats are open, in epoch milliseconds.
 */
class FakeReservationChatRepository(
    var currentUid: String,
    private val now: () -> Long = System::currentTimeMillis,
) : ReservationChatRepository {
  /** While non-null, [send] throws it and changes nothing. */
  var forcedFailure: Throwable? = null

  /**
   * Whether the phone is offline. Then [send] returns [WriteConfirmation.QUEUED] with a pending
   * message. Going back online confirms those messages.
   */
  var offline = false
    set(value) {
      field = value
      if (!value) {
        messages.update { all ->
          all.mapValues { (_, list) -> list.map { it.copy(pendingWrite = false) } }
        }
      }
    }

  private val reservations = MutableStateFlow<Map<String, Reservation>>(emptyMap())
  private val messages = MutableStateFlow<Map<String, List<ReservationChatMessage>>>(emptyMap())
  private var nextMessageId = 0

  /** Adds [reservation], or replaces the one with its id, e.g. to cancel it. */
  fun putReservation(reservation: Reservation) {
    reservations.update { it + (reservation.id to reservation) }
  }

  override fun observeMessages(reservationId: String): Flow<List<ReservationChatMessage>> =
      messages
          .map { all -> all[reservationId].orEmpty().sortedBy { it.sentAt } }
          .distinctUntilChanged()

  override suspend fun send(reservationId: String, text: String): WriteConfirmation {
    forcedFailure?.let { throw it }
    val reservation =
        reservations.value[reservationId]
            ?: throw NoSuchElementException("No reservation with id $reservationId")
    val time = now()
    check(reservation.isChatOpenAt(time)) { "The chat of $reservationId isn't open" }
    require(isValidMessageText(text)) {
      "A message is not blank and at most $MAX_MESSAGE_LENGTH characters"
    }
    val message =
        ReservationChatMessage(
            id = "m${nextMessageId++}",
            senderUid = currentUid,
            senderRole = if (currentUid == reservation.venueId) Role.VENUE else Role.EXPLORER,
            text = text,
            sentAt = time,
            pendingWrite = offline,
        )
    messages.update { it + (reservationId to it[reservationId].orEmpty() + message) }
    return if (offline) WriteConfirmation.QUEUED else WriteConfirmation.CONFIRMED
  }

  /**
   * Filters at [now] each time a reservation or a message changes. Pending messages don't count:
   * the summary is written once the server has the message.
   */
  override fun observeOpenChatsOf(venueId: String): Flow<List<ReservationChatSummary>> =
      combine(reservations, messages) { allReservations, allMessages ->
            val time = now()
            allReservations.values
                .filter { it.venueId == venueId && it.isChatOpenAt(time) }
                .mapNotNull { summaryOf(it, allMessages[it.id].orEmpty()) }
                .sortedByDescending { it.lastMessageAt }
          }
          .distinctUntilChanged()

  /** The summary of the open chat of [reservation], or null without a message the server has. */
  private fun summaryOf(
      reservation: Reservation,
      messages: List<ReservationChatMessage>,
  ): ReservationChatSummary? {
    val closesAt = checkNotNull(reservation.chatClosesAt) { "An open chat has a closing time" }
    val last =
        messages.filterNot { it.pendingWrite }.sortedBy { it.sentAt }.lastOrNull() ?: return null
    return ReservationChatSummary(
        reservationId = reservation.id,
        venueId = reservation.venueId,
        lastMessageText = last.text,
        lastSenderUid = last.senderUid,
        lastMessageAt = last.sentAt,
        closesAt = closesAt,
    )
  }
}
