// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.LENA
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.MINUTE_MILLIS
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.NOW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests which nearby explorers [ExplorerFilters] let through, and until when. */
class ExplorerFiltersTest {
  private fun lena(meters: Double? = 200.0, minutesLeft: Long = 120) =
      LENA.copy(distanceMeters = meters, availableUntil = NOW + minutesLeft * MINUTE_MILLIS)

  @Test
  fun withoutFiltersEveryExplorerPasses() {
    assertFalse(ExplorerFilters().isActive)
    assertTrue(ExplorerFilters().matches(lena(meters = 4_900.0, minutesLeft = 1), NOW))
  }

  // 80 m a minute, rounded up as the cards show it: 400 m is 5 min, 401 m is 6
  @Test
  fun aWalkKeepsTheExplorersWithinItsMinutesAndThoseWithNoDistance() {
    val filters = ExplorerFilters(walk = WalkFilter.WITHIN_5_MIN)

    assertTrue(filters.isActive)
    assertTrue(filters.matches(lena(meters = 400.0), NOW))
    assertFalse(filters.matches(lena(meters = 401.0), NOW))
    assertTrue(filters.matches(lena(meters = null), NOW))
  }

  @Test
  fun freeForKeepsTheExplorersWithAtLeastThatLongLeft() {
    val filters = ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_1_H)

    assertTrue(filters.matches(lena(minutesLeft = 60), NOW))
    assertFalse(filters.matches(lena(minutesLeft = 60), NOW + 1))
    assertFalse(filters.matches(lena(minutesLeft = 59), NOW))
  }

  // The longest option matches the visibility card's 3 h preset
  @Test
  fun threeHoursKeepsOnlyTheExplorersFreeForThreeHoursOrMore() {
    val filters = ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_3_H)

    assertTrue(filters.matches(lena(minutesLeft = 180), NOW))
    assertFalse(filters.matches(lena(minutesLeft = 179), NOW))
  }

  @Test
  fun anExplorerMustPassBothFilters() {
    val filters = ExplorerFilters(WalkFilter.WITHIN_5_MIN, FreeForFilter.AT_LEAST_1_H)

    assertTrue(filters.matches(lena(meters = 300.0, minutesLeft = 90), NOW))
    assertFalse(filters.matches(lena(meters = 900.0, minutesLeft = 90), NOW))
    assertFalse(filters.matches(lena(meters = 300.0, minutesLeft = 30), NOW))
  }

  @Test
  fun theNextChangeIsWhenTheFirstExplorerHasTooLittleLeft() {
    val filters = ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_1_H)
    val explorers = listOf(lena(minutesLeft = 90), lena(minutesLeft = 70), lena(minutesLeft = 30))

    assertEquals(NOW + 10 * MINUTE_MILLIS + 1, filters.nextChange(explorers, NOW))
    assertNull(ExplorerFilters(walk = WalkFilter.WITHIN_5_MIN).nextChange(explorers, NOW))
  }
}
