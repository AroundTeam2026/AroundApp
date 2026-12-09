// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AroundNotificationTest {
  /**
   * [PROOF_TO_REVIEW_DATA] with another [kind] or [route], and a chat id too, so any kind reads
   * whether its subject is a reservation or a chat.
   */
  private fun data(kind: String = "proof", route: String = "venue_dashboard") =
      PROOF_TO_REVIEW_DATA + mapOf("kind" to kind, "route" to route, "chatId" to "chat-1")

  @Test
  fun readsTheTextAndTheReservation() {
    assertEquals(PROOF_TO_REVIEW, AroundNotification.fromData(PROOF_TO_REVIEW_DATA))
  }

  @Test
  fun picksTheChannelOfTheKindAndTheRole() {
    val channels =
        mapOf(
            ("reservation" to "quests") to NotificationChannelKind.RESERVATIONS,
            ("proof" to "quests") to NotificationChannelKind.PROOFS,
            ("reservation" to "venue_dashboard") to NotificationChannelKind.BOOKING_REQUESTS,
            ("proof" to "venue_dashboard") to NotificationChannelKind.PROOFS_TO_REVIEW,
            ("cancellation" to "venue_dashboard") to NotificationChannelKind.CANCELLATIONS,
            ("message" to "chat") to NotificationChannelKind.MESSAGES,
        )
    channels.forEach { (message, channel) ->
      val (kind, route) = message
      assertEquals(
          message.toString(),
          channel,
          AroundNotification.fromData(data(kind, route))?.channel,
      )
      // #711: a tap shows the screen of the route the notification came with
      assertEquals(message.toString(), route, channel.route)
    }
  }

  // #944: an approved proof's quest is in the history, and an older app ignores the field
  @Test
  fun anApprovedProofOpensTheHistory() {
    val approved = AroundNotification.fromData(data("proof", "quests") + ("opens" to "history"))

    assertEquals(true, approved?.opensHistory)
    assertEquals(NotificationRoutes.HISTORY, approved?.route)
  }

  // Only the explorer's proofs have a history to open
  @Test
  fun onlyAnExplorersProofOpensTheHistory() {
    listOf("reservation" to "quests", "proof" to "venue_dashboard").forEach { (kind, route) ->
      val notification = AroundNotification.fromData(data(kind, route) + ("opens" to "history"))

      assertEquals(route, notification?.route)
    }
  }

  // #737: a chat message is about its chat, which a newer message of the same chat replaces
  @Test
  fun readsAChatMessageWithItsChat() {
    assertEquals(CHAT_MESSAGE, AroundNotification.fromData(CHAT_MESSAGE_DATA))
  }

  @Test
  fun aReservationChatKeepsItsDiscriminatorOnTheMessagesChannel() {
    val notification = AroundNotification.fromData(CHAT_MESSAGE_DATA + ("reservationId" to "r1"))

    assertEquals(CHAT_MESSAGE.copy(reservationId = "r1"), notification)
  }

  @Test
  fun aChatMessageNeedsItsChatNotAReservation() {
    val withoutChat = CHAT_MESSAGE_DATA - "chatId" + ("reservationId" to "r1")

    assertNull(AroundNotification.fromData(withoutChat))
    // The other fields are required alike for every kind: ignoresAMessageMissingAField covers them
    assertNull(AroundNotification.fromData(CHAT_MESSAGE_DATA - "chatId"))
  }

  @Test
  fun aMessageIsOnlyForAChatAndAChatOnlyForMessages() {
    assertNull(AroundNotification.fromData(CHAT_MESSAGE_DATA + ("route" to "quests")))
    assertNull(AroundNotification.fromData(CHAT_MESSAGE_DATA + ("route" to "venue_dashboard")))
    listOf("reservation", "proof", "cancellation").forEach { kind ->
      assertNull(kind, AroundNotification.fromData(CHAT_MESSAGE_DATA + ("kind" to kind)))
    }
  }

  @Test
  fun anExplorerIsNeverToldAboutACancellation() {
    assertNull(AroundNotification.fromData(data("cancellation", "quests")))
  }

  @Test
  fun ignoresAnUnknownKindOrRoute() {
    assertNull(AroundNotification.fromData(data(kind = "chat")))
    assertNull(AroundNotification.fromData(data(route = "profile")))
  }

  @Test
  fun ignoresAMessageMissingAField() {
    listOf("title", "body", "kind", "route", "reservationId").forEach { field ->
      assertNull(field, AroundNotification.fromData(data() - field))
    }
  }
}
