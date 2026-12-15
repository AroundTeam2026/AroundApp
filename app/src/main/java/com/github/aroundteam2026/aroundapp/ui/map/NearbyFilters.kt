// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.Reward

/**
 * How far from the explorer a nearby quest may be.
 *
 * @property maxMeters The farthest a quest may be, inclusive, or null for any distance.
 */
enum class DistanceFilter(val maxMeters: Double?) {
  ANY(null),
  WITHIN_500_M(500.0),
  WITHIN_1_KM(1_000.0),
  WITHIN_3_KM(3_000.0),
}

/** Which reward a nearby quest must have: the types a venue picks from when it creates a quest. */
enum class RewardFilter {
  /** Any reward, or none. */
  ANY,
  /** A discount. */
  DISCOUNT,
  /** A free item. */
  FREE_ITEM,
  /** A reward that is neither a discount nor a free item. */
  OTHER,
}

/**
 * The filters the explorer chose for the nearby quests and the map's pins. Without them, every
 * quest is listed and every pin shown.
 *
 * @property distance How far a quest may be. It only applies to quests with a distance, so it waits
 *   while the explorer's position is unknown.
 * @property reward Which reward a quest must have.
 */
data class NearbyFilters(
    val distance: DistanceFilter = DistanceFilter.ANY,
    val reward: RewardFilter = RewardFilter.ANY,
) {
  /** Whether a filter is set, so some quests may be left out. */
  val isActive: Boolean
    get() = distance != DistanceFilter.ANY || reward != RewardFilter.ANY

  /** Whether [quest] passes both filters. */
  fun matches(quest: NearbyQuest): Boolean =
      isNear(quest.distanceMeters) && isRewarded(quest.reward)

  /**
   * The first of [pin]'s quests that passes both filters, which its card features, or null when
   * none does. Its quests are all as far as it is.
   */
  fun firstMatch(pin: VenuePin): Quest? =
      if (isNear(pin.distanceMeters)) pin.quests.firstOrNull { isRewarded(it.reward) } else null

  private fun isNear(meters: Double?): Boolean {
    val max = distance.maxMeters
    return max == null || meters == null || meters <= max
  }

  private fun isRewarded(questReward: Reward?): Boolean =
      when (reward) {
        RewardFilter.ANY -> true
        RewardFilter.DISCOUNT -> questReward is Reward.Discount
        RewardFilter.FREE_ITEM -> questReward is Reward.FreeItem
        RewardFilter.OTHER -> questReward is Reward.Other
      }
}
