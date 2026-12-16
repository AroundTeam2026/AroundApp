// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp

import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VenueSignOutTest {
  // A second venue on the same phone must not be told about the first venue's refusal
  @Test
  fun signingOutForgetsTheVenuesRefusalsAndSignsOut() {
    var signedOut = false

    val container = TestAppContainer()

    venueSignOut(container, VENUE_ID) { signedOut = true }

    assertEquals(listOf(VENUE_ID), container.forgottenVenues)
    assertTrue(container.forgottenExplorers.isEmpty())
    assertTrue(signedOut)
  }
}
