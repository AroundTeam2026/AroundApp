// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests that [SandboxRefusals] keeps each user's refused writes, in memory only. */
class SandboxRefusalsTest {
  private val refusals = SandboxRefusals { 1_000L }

  private val pending: Reservation = adasBooking().copy(id = "booking")

  /** Books the quest, then hears the booking vanish, as when the server refuses it. */
  private fun refuseABooking() {
    val writes = refusals.ofExplorer("ada")
    val hearing = writes.hearing()
    writes.record("booking", "quest")
    hearing.refusedIn(listOf(pending))
    hearing.refusedIn(emptyList())
  }

  private fun refuseAQuest() {
    val unsent: Quest = testQuest().copy(pendingWrite = true)
    refusals.ofVenue("venue").hear(listOf(unsent))
    refusals.ofVenue("venue").hear(emptyList())
  }

  @Test
  fun anExplorersRefusalIsSharedByTheirScreensUntilTheyBookAgain() {
    refuseABooking()

    val writes = refusals.ofExplorer("ada")
    assertSame(writes, refusals.ofExplorer("ada"))
    assertEquals(setOf("quest"), writes.refusedQuests)
    assertTrue(refusals.ofExplorer("someone-else").refusedQuests.isEmpty())

    writes.record("again", "quest")
    assertTrue(writes.refusedQuests.isEmpty())
  }

  @Test
  fun aVenuesRefusalIsToldOnce() {
    refuseAQuest()

    val writes = refusals.ofVenue("venue")
    assertTrue(writes.hasUnreportedRefusal)
    writes.markReported()
    assertFalse(refusals.ofVenue("venue").hasUnreportedRefusal)
  }

  @Test
  fun forgettingStartsTheUserClean() {
    refuseABooking()
    refuseAQuest()
    val before = refusals.ofExplorer("ada")

    refusals.forgetExplorer("ada")
    refusals.forgetVenue("venue")

    assertNotSame(before, refusals.ofExplorer("ada"))
    assertTrue(refusals.ofExplorer("ada").refusedQuests.isEmpty())
    assertFalse(refusals.ofVenue("venue").hasUnreportedRefusal)
  }
}
