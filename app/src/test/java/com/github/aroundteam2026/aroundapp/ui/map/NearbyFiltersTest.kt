// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.DiscountUnit
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.ui.quest.TestAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests which nearby quests and pins [NearbyFilters] let through. */
class NearbyFiltersTest {

  private val discount = Reward.Discount(15.0, DiscountUnit.PERCENT, specifics = null)
  private val freeItem = Reward.FreeItem("Coffee", specifics = null)
  private val other = Reward.Other("A tour of the kitchen")

  /** The venue of every quest and pin here. */
  private val venueId = "venue"
  private val venueName = "Café Lumen"
  private val venueLocation = Location(46.5220, 6.6330)
  private val venueRadiusMeters = 120

  private fun quest(reward: Reward? = null, distanceMeters: Double? = null) =
      NearbyQuest(
          venueId = venueId,
          venueName = venueName,
          avatar = TestAvatar(venueId),
          questId = "quest",
          title = "Find the hidden fox",
          reward = reward,
          minPartySize = 1,
          exactPartySize = false,
          distanceMeters = distanceMeters,
      )

  @Test
  fun noFilterLetsEveryQuestThrough() {
    val filters = NearbyFilters()

    assertFalse(filters.isActive)
    listOf(null, discount, freeItem, other).forEach {
      assertTrue(filters.matches(quest(it, distanceMeters = 4_900.0)))
    }
  }

  @Test
  fun aDistanceKeepsTheQuestsWithinItIncludingItsEdge() {
    val filters = NearbyFilters(distance = DistanceFilter.WITHIN_1_KM)

    assertTrue(filters.isActive)
    assertTrue(filters.matches(quest(distanceMeters = 999.0)))
    assertTrue(filters.matches(quest(distanceMeters = 1_000.0)))
    assertFalse(filters.matches(quest(distanceMeters = 1_000.5)))
  }

  @Test
  fun eachDistanceHasItsOwnLimit() {
    assertEquals(
        listOf(null, 500.0, 1_000.0, 3_000.0),
        DistanceFilter.entries.map { it.maxMeters },
    )
  }

  @Test
  fun withoutTheExplorersPositionTheDistanceLetsEveryQuestThrough() {
    // The quests have no distance then, and the filters can't be set; one chosen earlier waits
    assertTrue(
        NearbyFilters(distance = DistanceFilter.WITHIN_500_M).matches(quest(distanceMeters = null))
    )
  }

  @Test
  fun discountKeepsOnlyDiscounts() {
    val filters = NearbyFilters(reward = RewardFilter.DISCOUNT)

    assertTrue(filters.isActive)
    assertTrue(filters.matches(quest(discount)))
    listOf(null, freeItem, other).forEach { assertFalse(filters.matches(quest(it))) }
  }

  @Test
  fun freeItemKeepsOnlyFreeItems() {
    val filters = NearbyFilters(reward = RewardFilter.FREE_ITEM)

    assertTrue(filters.isActive)
    assertTrue(filters.matches(quest(freeItem)))
    listOf(null, discount, other).forEach { assertFalse(filters.matches(quest(it))) }
  }

  // #1073: it kept free items too, though a venue's "Other" reward is never one
  @Test
  fun otherKeepsOnlyOtherRewards() {
    val filters = NearbyFilters(reward = RewardFilter.OTHER)

    assertTrue(filters.matches(quest(other)))
    listOf(null, discount, freeItem).forEach { assertFalse(filters.matches(quest(it))) }
  }

  @Test
  fun aQuestMustMatchBothFilters() {
    val filters = NearbyFilters(DistanceFilter.WITHIN_500_M, RewardFilter.DISCOUNT)

    assertTrue(filters.matches(quest(discount, distanceMeters = 400.0)))
    assertFalse(filters.matches(quest(discount, distanceMeters = 600.0)))
    assertFalse(filters.matches(quest(other, distanceMeters = 400.0)))
  }

  @Test
  fun aPinsFirstMatchIsItsFirstQuestThatPassesBothFilters() {
    val pin = pin(listOf(null, other, discount, discount), distanceMeters = 400.0)

    val discountNearby = NearbyFilters(DistanceFilter.WITHIN_500_M, RewardFilter.DISCOUNT)
    assertEquals("q2", discountNearby.firstMatch(pin)?.id)
    assertEquals("q0", NearbyFilters().firstMatch(pin)?.id)
  }

  @Test
  fun aPinTooFarOrWithoutTheRewardHasNoMatch() {
    val within500m = NearbyFilters(DistanceFilter.WITHIN_500_M)
    assertNull(within500m.firstMatch(pin(listOf(discount), distanceMeters = 600.0)))
    assertNull(NearbyFilters(reward = RewardFilter.DISCOUNT).firstMatch(pin(listOf(null, other))))
  }

  @Test
  fun withoutTheExplorersPositionTheDistanceLetsEveryPinThrough() {
    assertEquals("q0", NearbyFilters(DistanceFilter.WITHIN_500_M).firstMatch(pin(listOf(null)))?.id)
  }

  /** A pin of [venueId] with one quest per reward of [rewards], `q0` first. */
  private fun pin(rewards: List<Reward?>, distanceMeters: Double? = null): VenuePin {
    val quests = rewards.mapIndexed { i, reward ->
      testQuest(id = "q$i", venueId = venueId, reward = reward)
    }
    return VenuePin(
        key = venueId,
        venueId = venueId,
        venueName = venueName,
        location = venueLocation,
        icon = VenueAvatar.QuestFlag,
        avatar = TestAvatar(venueId),
        featuredQuest = quests.first(),
        otherQuestCount = quests.size - 1,
        quests = quests,
        distanceMeters = distanceMeters,
        areaRadiusMeters = venueRadiusMeters,
    )
  }
}
