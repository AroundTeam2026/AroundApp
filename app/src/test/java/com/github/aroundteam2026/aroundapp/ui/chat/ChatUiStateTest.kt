// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules the explorer and reservation chat states derive from their input. */
class ChatUiStateTest {

  private val atLimit = "a".repeat(MAX_MESSAGE_LENGTH)

  @Test
  fun inputTooLong_countsTheTrimmedText() {
    assertFalse(ChatUiState(input = "  $atLimit \n").inputTooLong)
    assertTrue(ChatUiState(input = "${atLimit}a").inputTooLong)
  }

  @Test
  fun reservationInputTooLong_countsTheTrimmedText() {
    assertFalse(ReservationChatUiState(input = "  $atLimit \n").inputTooLong)
    assertTrue(ReservationChatUiState(input = "${atLimit}a").inputTooLong)
  }
}
