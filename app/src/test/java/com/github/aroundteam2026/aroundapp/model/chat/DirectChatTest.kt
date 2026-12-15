// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectChatTest {
  private val chat =
      DirectChat(
          id = "alice_bob",
          memberUids = listOf("alice", "bob"),
          createdAt = 0,
          closesAt = 10,
      )

  @Test
  fun directChatId_isTheSameInEitherOrder() {
    assertEquals("alice_bob", directChatId("alice", "bob"))
    assertEquals("alice_bob", directChatId("bob", "alice"))
  }

  @Test
  fun directChatId_refusesTheSameUidTwice() {
    assertThrows(IllegalArgumentException::class.java) { directChatId("alice", "alice") }
  }

  @Test
  fun isOpenAt_isTrueUntilClosesAt() {
    assertTrue(chat.isOpenAt(9))
    assertFalse(chat.isOpenAt(10))
  }

  @Test
  fun otherMemberOf_returnsTheOtherExplorer() {
    assertEquals("bob", chat.otherMemberOf("alice"))
    assertEquals("alice", chat.otherMemberOf("bob"))
  }

  @Test
  fun otherMemberOf_refusesANonMember() {
    assertThrows(IllegalArgumentException::class.java) { chat.otherMemberOf("carol") }
  }

  @Test
  fun otherMemberOfDirectChatId_readsTheOtherExplorerFromEitherSide() {
    assertEquals("bob", otherMemberOfDirectChatId("alice_bob", "alice"))
    assertEquals("alice", otherMemberOfDirectChatId("alice_bob", "bob"))
  }

  @Test
  fun otherMemberOfDirectChatId_keepsAnUnderscoreInTheOtherUid() {
    assertEquals("b_ob", otherMemberOfDirectChatId("alice_b_ob", "alice"))
    assertEquals("a_lice", otherMemberOfDirectChatId("a_lice_bob", "bob"))
  }

  @Test
  fun otherMemberOfDirectChatId_isNullForANonMember() {
    assertNull(otherMemberOfDirectChatId("alice_bob", "carol"))
    assertNull(otherMemberOfDirectChatId("alice_bob", "ali"))
  }

  @Test
  fun isValidMessageText_refusesBlankAndTooLongTexts() {
    assertTrue(isValidMessageText("a".repeat(MAX_MESSAGE_LENGTH)))
    assertFalse(isValidMessageText("a".repeat(MAX_MESSAGE_LENGTH + 1)))
    assertFalse(isValidMessageText("  \n"))
  }

  @Test
  fun isMessageTooLong_isTrueOnlyPastTheLimit() {
    assertFalse(isMessageTooLong(""))
    assertFalse(isMessageTooLong("a".repeat(MAX_MESSAGE_LENGTH)))
    assertTrue(isMessageTooLong("a".repeat(MAX_MESSAGE_LENGTH + 1)))
  }
}
