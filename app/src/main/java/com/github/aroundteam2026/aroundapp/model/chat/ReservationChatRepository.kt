// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.Flow

/** The chats between a reservation's party and its venue. Each is under its reservation's id. */
interface ReservationChatRepository {
  /**
   * Emits the messages of the reservation's chat, oldest first, and again when one arrives. They
   * stay readable once the chat is closed; none if nobody wrote.
   *
   * @throws Exception from the flow if the backend stops the listener (e.g. permission denied after
   *   sign-out, or after the member withdraws from the party). Collectors must catch it, e.g. with
   *   `.catch`, or it crashes their scope.
   */
  fun observeMessages(reservationId: String): Flow<List<ReservationChatMessage>>

  /**
   * Sends [text] as the signed-in user. Offline it returns [WriteConfirmation.QUEUED], and the
   * message has [ReservationChatMessage.pendingWrite] until the server has it.
   *
   * @param onRefusedLater Called if the server refuses a [WriteConfirmation.QUEUED] message once
   *   the phone reconnects, e.g. as the chat closed meanwhile (#1036). The message then leaves
   *   [observeMessages].
   * @throws Exception if the reservation doesn't exist, if its chat isn't open (see
   *   [isChatOpenAt]), if the text isn't valid (see [isValidMessageText]), or if the write failed.
   */
  suspend fun send(
      reservationId: String,
      text: String,
      onRefusedLater: (Throwable) -> Unit = {},
  ): WriteConfirmation

  /**
   * Emits the open chats of the venue that have messages, the latest message first, and again when
   * that list changes.
   *
   * A chat that closes while this is watched may stay in the list: the caller checks
   * [ReservationChatSummary.isOpenAt].
   *
   * @throws Exception from the flow if the backend stops the listener (e.g. permission denied after
   *   sign-out). Collectors must catch it, e.g. with `.catch`, or it crashes their scope.
   */
  fun observeOpenChatsOf(venueId: String): Flow<List<ReservationChatSummary>>
}
