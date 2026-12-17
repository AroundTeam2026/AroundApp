// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests which pins the map groups into one marker at a zoom (#1107), and where a tap zooms. */
class PinGroupsTest {

  private val origin = Location(46.5191, 6.5668)

  /**
   * A pin keyed [key], [dpEast] east of [origin] on screen at [ZOOM]: along a line of latitude,
   * degrees of longitude map evenly to dp.
   */
  private fun pinAt(key: String, dpEast: Double): VenuePin {
    val quest = testQuest(id = key, venueId = key)
    return VenuePin(
        key = key,
        venueId = key,
        venueName = key,
        location = Location(origin.lat, origin.lng + dpEast * DEGREES_PER_DP_AT_ZOOM),
        icon = VenueAvatar.QuestFlag,
        avatar = VenueAvatar.Initials(key),
        featuredQuest = quest,
        otherQuestCount = 0,
        quests = listOf(quest),
        distanceMeters = null,
        areaRadiusMeters = AREA_RADIUS_METERS,
    )
  }

  private fun keysOf(groups: List<PinGroup>) = groups.map { group -> group.pins.map { it.key } }

  @Test
  fun pinsCloserThanAPinsWidthShowAsOneGroup() {
    val groups = groupPins(listOf(pinAt("a", 0.0), pinAt("b", HALF_A_PIN)), ZOOM, null, PIN_DP)

    assertEquals(listOf(listOf("a", "b")), keysOf(groups))
    assertTrue(groups.single().isGroup)
  }

  @Test
  fun pinsAPinsWidthApartStayApart() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", PIN_DP.toDouble()))

    assertEquals(listOf(listOf("a"), listOf("b")), keysOf(groupPins(pins, ZOOM, null, PIN_DP)))
  }

  @Test
  fun zoomingOutGroupsPinsThatStoodApart() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", PIN_DP * 1.5))

    assertEquals(2, groupPins(pins, ZOOM, null, PIN_DP).size)
    assertEquals(1, groupPins(pins, ZOOM - 1, null, PIN_DP).size)
  }

  @Test
  fun aTapZoomsJustPastWhereTheGroupsPinsSeparate() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", HALF_A_PIN))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    // Twice as close as a pin is wide, so they separate one step in, then a little further
    assertEquals(ZOOM + 1 + ZOOM_PAST_SEPARATION, group.zoomToSeparate, ZOOM_TOLERANCE)
    assertEquals(2, groupPins(pins, group.zoomToSeparate, null, PIN_DP).size)
  }

  @Test
  fun aGroupSeparatesAtTheZoomOfItsClosestPins() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", PIN_DP / 4.0), pinAt("c", HALF_A_PIN))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    // Each pin is a quarter of a pin from the next, the closest any two are
    assertEquals(ZOOM + 2 + ZOOM_PAST_SEPARATION, group.zoomToSeparate, ZOOM_TOLERANCE)
    assertEquals(3, groupPins(pins, group.zoomToSeparate, null, PIN_DP).size)
  }

  @Test
  fun theOpenPinIsNeverGroupedSoItsCardStays() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", HALF_A_PIN), pinAt("c", HALF_A_PIN / 2))

    val groups = groupPins(pins, ZOOM, selectedPinKey = "a", PIN_DP)
    assertEquals(listOf(listOf("a"), listOf("b", "c")), keysOf(groups))
    assertTrue(groups.first().isOpen("a"))
  }

  @Test
  fun aPinJoinsOnlyTheGroupOfAPinItOverlaps() {
    // c overlaps b, but not a, which starts the group
    val pins = listOf(pinAt("a", 0.0), pinAt("b", HALF_A_PIN), pinAt("c", PIN_DP * 1.2))

    assertEquals(listOf(listOf("a", "b"), listOf("c")), keysOf(groupPins(pins, ZOOM, null, PIN_DP)))
  }

  @Test
  fun pinsOnTheSameSpotStayStackedAsTheyNeverSeparate() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", 0.0))

    assertEquals(listOf(listOf("a"), listOf("b")), keysOf(groupPins(pins, ZOOM, null, PIN_DP)))
  }

  @Test
  fun noGroupAsksForMoreThanTheDeepestZoom() {
    // Just far enough apart to separate at the deepest zoom
    val apart = PIN_DP * 2.0.pow((ZOOM - MAX_SEPARATION_ZOOM).toDouble()) * 1.01
    val group = groupPins(listOf(pinAt("a", 0.0), pinAt("b", apart)), ZOOM, null, PIN_DP).single()

    assertTrue(group.zoomToSeparate <= MAX_SEPARATION_ZOOM + ZOOM_PAST_SEPARATION)
  }

  @Test
  fun aPinAloneIsNoGroup() {
    val alone = groupPins(listOf(pinAt("a", 0.0)), ZOOM, null, PIN_DP).single()

    assertEquals(listOf("a"), alone.pins.map { it.key })
    assertTrue(!alone.isGroup)
    assertEquals(origin, alone.location)
  }

  @Test
  fun noPinsMeanNoMarkers() {
    assertEquals(emptyList<PinGroup>(), groupPins(emptyList(), ZOOM, null, PIN_DP))
  }

  private companion object {
    const val ZOOM = 15f
    /** A pin's width in dp, as the default marker style draws it. */
    const val PIN_DP = 44f
    const val HALF_A_PIN = PIN_DP / 2.0
    const val AREA_RADIUS_METERS = 50
    const val ZOOM_TOLERANCE = 1e-3f
    /** The world is 256 dp wide at zoom 0, twice as wide each zoom step, and 360° around. */
    val DEGREES_PER_DP_AT_ZOOM = 360.0 / (256.0 * 2.0.pow(ZOOM.toDouble()))
  }
}
