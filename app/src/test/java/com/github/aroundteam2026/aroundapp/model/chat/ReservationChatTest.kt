// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.EXPLORER_UID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests when a reservation's chat is open. */
class ReservationChatTest {
  private val approved =
      Reservation(
          id = RESERVATION_ID,
          questId = "quest",
          venueId = VENUE_ID,
          slotStart = CREATED_AT,
          status = ReservationStatus.APPROVED,
          createdAt = CREATED_AT,
          approvedAt = APPROVED_AT,
      )

  @Test
  fun chatClosesAt_is24HoursAfterTheApproval() {
    assertEquals(CLOSES_AT, approved.chatClosesAt)
  }

  @Test
  fun isChatOpenAt_untilTheClosingTime() {
    assertTrue(approved.isChatOpenAt(APPROVED_AT))
    assertTrue(approved.isChatOpenAt(CLOSES_AT - 1))
    assertFalse(approved.isChatOpenAt(CLOSES_AT))
  }

  @Test
  fun isChatOpenAt_onlyWhileTheReservationIsApproved() {
    for (status in ReservationStatus.entries - ReservationStatus.APPROVED) {
      assertFalse("$status", approved.copy(status = status).isChatOpenAt(APPROVED_AT))
    }
  }

  /** Reservations approved by an app version that doesn't store approvedAt have no chat. */
  @Test
  fun withoutAnApprovalTime_theChatNeverOpens() {
    val old = approved.copy(approvedAt = null)

    assertNull(old.chatClosesAt)
    assertFalse(old.isChatOpenAt(APPROVED_AT))
  }

  @Test
  fun summaryIsOpenAt_untilItsClosingTime() {
    val summary =
        ReservationChatSummary(
            reservationId = RESERVATION_ID,
            venueId = VENUE_ID,
            lastMessageText = "Hi",
            lastSenderUid = EXPLORER_UID,
            lastMessageAt = APPROVED_AT,
            closesAt = CLOSES_AT,
        )

    assertTrue(summary.isOpenAt(CLOSES_AT - 1))
    assertFalse(summary.isOpenAt(CLOSES_AT))
  }

  private companion object {
    const val CREATED_AT = 1_000_000L
    const val APPROVED_AT = CREATED_AT + ChatFixtures.HOUR
    const val CLOSES_AT = APPROVED_AT + 24 * ChatFixtures.HOUR
  }
}
