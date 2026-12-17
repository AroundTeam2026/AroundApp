// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatSummary
import com.github.aroundteam2026.aroundapp.model.chat.chatClosesAt
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.chat.isChatOpenAt
import com.github.aroundteam2026.aroundapp.model.chat.isOpenAt
import com.github.aroundteam2026.aroundapp.model.chat.isValidMessageText
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * [DirectChatRepository] that lasts as long as the tutorial. Its messages are kept here, as no step
 * of a tutorial reads them; times come from the clock of [world].
 */
class SandboxDirectChatRepository(private val world: SandboxWorld) : DirectChatRepository {
  private data class Conversation(val chat: DirectChat, val messages: List<ChatMessage>)

  private val conversations = MutableStateFlow<Map<String, Conversation>>(emptyMap())

  override suspend fun startChat(myUid: String, otherUid: String): Result<String> = runCatching {
    val id = directChatId(myUid, otherUid)
    val start = world.now()
    val members = listOf(myUid, otherUid).sorted()
    val chat = DirectChat(id, members, start, start + CHAT_DURATION.inWholeMilliseconds)
    conversations.update {
      if (it[id]?.chat?.isOpenAt(start) == true) it
      else it + (id to Conversation(chat, emptyList()))
    }
    id
  }

  override fun observeChat(chatId: String): Flow<DirectChat?> =
      conversations.map { it[chatId]?.chat }.distinctUntilChanged()

  override fun observeMessages(chatId: String): Flow<List<ChatMessage>> =
      conversations.map { it[chatId]?.messages.orEmpty() }.distinctUntilChanged()

  override suspend fun send(
      chatId: String,
      senderUid: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit,
  ): Result<WriteConfirmation> = runCatching {
    require(isValidMessageText(text)) { "The message is blank or too long" }
    val time = world.now()
    conversations.update {
      val (chat, earlier) = checkNotNull(it[chatId]) { "No chat $chatId" }
      check(chat.isOpenAt(time)) { "The chat $chatId is closed" }
      check(senderUid in chat.memberUids) { "$senderUid isn't in the chat $chatId" }
      val message = ChatMessage("message-${earlier.size + 1}", senderUid, text, time)
      it + (chatId to Conversation(chat, earlier + message))
    }
    WriteConfirmation.CONFIRMED
  }

  override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
      conversations
          .map { all ->
            all.values
                .map { it.chat }
                .filter { uid in it.memberUids && it.isOpenAt(world.now()) }
                .sortedByDescending { it.createdAt }
          }
          .distinctUntilChanged()
}

/**
 * [ReservationChatRepository] that lasts as long as the tutorial. Approving a booking of [world]
 * opens its chat; the messages are kept here, as no step of a tutorial reads them.
 *
 * @param senderUid Who is signed in to the tutorial, or null.
 */
class SandboxReservationChatRepository(
    private val world: SandboxWorld,
    private val senderUid: () -> String?,
) : ReservationChatRepository {
  /** The messages by reservation id, oldest first. */
  private val messages = MutableStateFlow<Map<String, List<ReservationChatMessage>>>(emptyMap())

  override fun observeMessages(reservationId: String): Flow<List<ReservationChatMessage>> =
      messages.map { it[reservationId].orEmpty() }.distinctUntilChanged()

  override suspend fun send(
      reservationId: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit,
  ): WriteConfirmation {
    val sender = checkNotNull(senderUid()) { "Nobody is signed in" }
    val time = world.now()
    val reservation = world.state.value.reservation(reservationId)
    check(reservation.isChatOpenAt(time)) { "The chat of $reservationId isn't open" }
    require(isValidMessageText(text)) { "The message is blank or too long" }
    val role = if (sender == reservation.venueId) Role.VENUE else Role.EXPLORER
    messages.update { all ->
      val earlier = all[reservationId].orEmpty()
      val id = "message-${earlier.size + 1}"
      all + (reservationId to earlier + ReservationChatMessage(id, sender, role, text, time))
    }
    return WriteConfirmation.CONFIRMED
  }

  override fun observeOpenChatsOf(venueId: String): Flow<List<ReservationChatSummary>> =
      combine(messages, world.observe { it.reservations }) { all, booked ->
            booked
                .filter { it.venueId == venueId && it.isChatOpenAt(world.now()) }
                .mapNotNull { summaryOf(it, all[it.id]?.lastOrNull()) }
                .sortedByDescending { it.lastMessageAt }
          }
          .distinctUntilChanged()

  /** What the venue's list shows of [reservation]'s chat; null without a [last] message. */
  private fun summaryOf(
      reservation: Reservation,
      last: ReservationChatMessage?,
  ): ReservationChatSummary? {
    val closesAt = reservation.chatClosesAt
    if (last == null || closesAt == null) return null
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
