// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.RESERVATION_CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests a tutorial's chats: [SandboxDirectChatRepository] and [SandboxReservationChatRepository].
 */
class SandboxChatsTest {
  private var now = 1_000L
  private val booked = approvedBooking { now }
  private val world = booked.first
  private val id = booked.second
  private var signedIn: String? = "ada"
  private val direct = SandboxDirectChatRepository(world)
  private val chats = SandboxReservationChatRepository(world) { signedIn }

  @Test
  fun aDirectChatShowsItsMessagesToBothExplorers() = runTest {
    val id = direct.startChat("a", "b").getOrThrow()
    assertEquals(id, direct.startChat("b", "a").getOrThrow())

    assertEquals(WriteConfirmation.CONFIRMED, direct.send(id, "a", "Hi").getOrThrow())
    now = 2_000L
    direct.send(id, "b", "Hello").getOrThrow()

    assertEquals(listOf("Hi", "Hello"), direct.observeMessages(id).first().map { it.text })
    assertEquals(listOf(id), direct.observeOpenChatsOf("b").first().map { it.id })
    assertTrue(direct.observeOpenChatsOf("c").first().isEmpty())
  }

  @Test
  fun aDirectChatClosesAndReopensEmpty() = runTest {
    val id = direct.startChat("a", "b").getOrThrow()
    direct.send(id, "a", "Hi")
    now += CHAT_DURATION.inWholeMilliseconds

    assertTrue(direct.send(id, "a", "Late").isFailure)
    assertTrue(direct.observeOpenChatsOf("a").first().isEmpty())

    direct.startChat("a", "b").getOrThrow()
    assertEquals(now, direct.observeChat(id).first()?.createdAt)
    assertTrue(direct.observeMessages(id).first().isEmpty())
  }

  @Test
  fun aDirectChatRefusesWhatTheRulesWould() = runTest {
    assertTrue(direct.startChat("a", "a").isFailure)
    assertTrue(direct.send("a_b", "a", "Hi").isFailure)
    assertNull(direct.observeChat("a_b").first())

    val id = direct.startChat("a", "b").getOrThrow()
    assertTrue(direct.send(id, "c", "Hi").isFailure)
    assertTrue(direct.send(id, "a", " ").isFailure)
  }

  @Test
  fun anApprovedBookingsChatIsListedWithItsLatestMessage() = runTest {
    assertTrue(chats.observeOpenChatsOf("venue").first().isEmpty())

    assertEquals(WriteConfirmation.CONFIRMED, chats.send(id, "We are here"))
    signedIn = "venue"
    chats.send(id, "Welcome")

    val messages = chats.observeMessages(id).first()
    assertEquals(listOf("We are here", "Welcome"), messages.map { it.text })
    assertEquals(listOf(Role.EXPLORER, Role.VENUE), messages.map { it.senderRole })
    val listed = chats.observeOpenChatsOf("venue").first().single()
    assertEquals(id, listed.reservationId)
    assertEquals("Welcome", listed.lastMessageText)
    assertEquals(now + RESERVATION_CHAT_DURATION.inWholeMilliseconds, listed.closesAt)
  }

  @Test
  fun aBookingsChatCloses() = runTest {
    chats.send(id, "We are here")
    now += RESERVATION_CHAT_DURATION.inWholeMilliseconds

    assertTrue(runCatching { chats.send(id, "Late") }.isFailure)
    assertTrue(chats.observeOpenChatsOf("venue").first().isEmpty())
    assertEquals(1, chats.observeMessages(id).first().size)
  }

  @Test
  fun aBookingsChatRefusesAMessageItCannotTake() = runTest {
    val pending = world.book(adasBooking(), "ada").getOrThrow()
    assertTrue(runCatching { chats.send(pending, "Hi") }.isFailure)
    assertTrue(runCatching { chats.send("none", "Hi") }.isFailure)

    assertTrue(runCatching { chats.send(id, " ") }.isFailure)
    signedIn = null
    assertTrue(runCatching { chats.send(id, "Hi") }.isFailure)
    assertTrue(chats.observeMessages(id).first().isEmpty())
  }
}
