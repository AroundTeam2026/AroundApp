// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import java.io.File

/**
 * Values shared by reservation, proof-upload and venue tests, so each test file doesn't redefine
 * its own copy. [RESERVATION_ID] is a reservation of [EXPLORER_UID] at [VENUE_ID], and
 * [OTHER_RESERVATION_ID] a second one. [PHOTO] is a proof photo for it and [RETAKE] the photo that
 * replaces it.
 */
object ReservationFixtures {
  const val RESERVATION_ID = "reservation-1"
  const val OTHER_RESERVATION_ID = "reservation-2"
  const val VENUE_ID = "cafe"
  const val EXPLORER_UID = "yusuf"
  val PHOTO = File("/data/user/0/app/files/proofs/proof-1.jpg")
  val RETAKE = File("/data/user/0/app/files/proofs/proof-2.jpg")
}
