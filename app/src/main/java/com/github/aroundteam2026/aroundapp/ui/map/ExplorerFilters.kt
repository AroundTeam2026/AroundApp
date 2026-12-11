// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.ui.quest.create.walkingMinutes

/** The longest walk to a nearby explorer, in the minutes their card shows, or null for any. */
enum class WalkFilter(val maxMinutes: Int?) {
  ANY(null),
  WITHIN_5_MIN(5),
  WITHIN_10_MIN(10),
  WITHIN_20_MIN(20),
}

/**
 * How many minutes a nearby explorer must still be free, or null for any. It counts the time left,
 * not the preset picked: an explorer who picked 3 h drops below [AT_LEAST_3_H] a moment later.
 */
enum class FreeForFilter(val minMinutes: Int?) {
  ANY(null),
  AT_LEAST_30_MIN(30),
  AT_LEAST_1_H(60),
  AT_LEAST_3_H(180),
}

/**
 * The filters the user chose for the nearby explorers, as [NearbyFilters] are for the quests.
 *
 * @property walk The longest walk to an explorer.
 * @property freeFor How long an explorer must still be free.
 */
data class ExplorerFilters(
    val walk: WalkFilter = WalkFilter.ANY,
    val freeFor: FreeForFilter = FreeForFilter.ANY,
) {
  /** Whether a filter is set, so some explorers may be left out. */
  val isActive: Boolean
    get() = this != ExplorerFilters()

  /** Whether [explorer] passes both filters at [now]; an unknown distance passes the walk. */
  fun matches(explorer: NearbyExplorer, now: Long): Boolean {
    val distance = explorer.distanceMeters
    val max = walk.maxMinutes
    val near = max == null || distance == null || walkingMinutes(distance) <= max
    val free = dropsOutAt(explorer)?.let { now < it } ?: true
    return near && free
  }

  /** The next moment after [now] when one of [explorers] has too little time left, or null. */
  fun nextChange(explorers: List<NearbyExplorer>, now: Long): Long? =
      explorers.mapNotNull(::dropsOutAt).filter { it > now }.minOrNull()

  /**
   * The first moment [explorer] has less than [FreeForFilter.minMinutes] left, or null for any. The
   * + 1 keeps exactly that long left passing.
   */
  private fun dropsOutAt(explorer: NearbyExplorer): Long? =
      freeFor.minMinutes?.let { explorer.availableUntil - it * MINUTE_MS + 1 }

  private companion object {
    const val MINUTE_MS = 60_000L
  }
}
