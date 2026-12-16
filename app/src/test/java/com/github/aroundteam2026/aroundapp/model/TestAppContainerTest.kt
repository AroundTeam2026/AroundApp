// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** Tests the container of fakes: what it keeps per user is the same for the same user. */
class TestAppContainerTest {
  private val container = TestAppContainer()

  @Test
  fun anExplorersRefusedWritesAreTheSameEveryTimeTheyAreAsked() {
    assertSame(container.refusedWrites("explorer"), container.refusedWrites("explorer"))
  }

  @Test
  fun anotherExplorerHasTheirOwnRefusedWrites() {
    assertNotSame(container.refusedWrites("explorer"), container.refusedWrites("another"))
  }

  @Test
  fun aVenuesRefusedQuestWritesAreTheSameEveryTimeTheyAreAsked() {
    assertSame(container.refusedQuestWrites("venue"), container.refusedQuestWrites("venue"))
  }

  @Test
  fun anotherVenueHasItsOwnRefusedQuestWrites() {
    assertNotSame(container.refusedQuestWrites("venue"), container.refusedQuestWrites("another"))
  }

  @Test
  fun aForgottenUserStartsWithNewRefusedWrites() {
    val explorers = container.refusedWrites("explorer")
    val venues = container.refusedQuestWrites("venue")

    container.forgetRefusedWrites("explorer")
    container.forgetRefusedQuestWrites("venue")

    assertNotSame(explorers, container.refusedWrites("explorer"))
    assertNotSame(venues, container.refusedQuestWrites("venue"))
    assertEquals(listOf("explorer"), container.forgottenExplorers)
    assertEquals(listOf("venue"), container.forgottenVenues)
  }
}
