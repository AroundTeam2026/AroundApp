// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus

/**
 * Values shared by the chat tests: [ME] chats with [LENA], named [LENA_NAME], at [NOW]. A
 * reservation's chat is the one of [approvedReservation].
 */
object ChatFixtures {
  const val ME = "me"
  const val LENA = "lena"
  const val LENA_NAME = "Lena M."
  /** Noon, 1 December 2026, in UTC. */
  const val NOW = 1_796_126_400_000L
  const val MINUTE = 60_000L
  const val HOUR = 60 * MINUTE

  const val QUEST_ID = "quest"
  /** When [approvedReservation] was made, and when its venue approved it. */
  const val CREATED_AT = 1_000_000L
  const val APPROVED_AT = CREATED_AT + HOUR

  /** A reservation at [venueId], approved at [APPROVED_AT], so its chat is open from then. */
  fun approvedReservation(id: String = RESERVATION_ID, venueId: String = VENUE_ID) =
      Reservation(
          id = id,
          questId = QUEST_ID,
          venueId = venueId,
          slotStart = CREATED_AT,
          status = ReservationStatus.APPROVED,
          createdAt = CREATED_AT,
          approvedAt = APPROVED_AT,
      )
}
