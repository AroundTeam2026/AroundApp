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

  // Review of #1130: zooming to where the closest pair separates pushed the other pins off screen
  @Test
  fun aTapStopsWhereTheWholeGroupStillFitsOnTheMap() {
    // A close pair, and a third pin farther along: all three overlap the first
    val pins = listOf(pinAt("a", 0.0), pinAt("b", CLOSE_DP), pinAt("c", FAR_DP))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    val target = group.cameraTarget(ZOOM, MAP_WIDTH_DP, MAP_HEIGHT_DP, MARGIN_DP)

    // The pair would separate deeper in, but there c would stand off the map
    assertTrue(target.zoom < group.zoomToSeparate)
    val room = MAP_WIDTH_DP - 2 * MARGIN_DP
    assertEquals(room.toDouble(), FAR_DP * 2.0.pow((target.zoom - ZOOM).toDouble()), DP_TOLERANCE)
    // There the pair still overlaps, so a second tap separates it, while c stands apart
    assertEquals(
        listOf(listOf("a", "b"), listOf("c")),
        keysOf(groupPins(pins, target.zoom, null, PIN_DP)),
    )
  }

  @Test
  fun aTapCentresOnTheMiddleOfTheGroupsPins() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", CLOSE_DP), pinAt("c", FAR_DP))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    val center = group.cameraTarget(ZOOM, MAP_WIDTH_DP, MAP_HEIGHT_DP, MARGIN_DP).center
    assertEquals(origin.lat, center.lat, DEGREES_TOLERANCE)
    assertEquals(origin.lng + FAR_DP / 2 * DEGREES_PER_DP_AT_ZOOM, center.lng, DEGREES_TOLERANCE)
  }

  @Test
  fun aGroupThatFitsWhenItsPinsSeparateZoomsThatFar() {
    val pins = listOf(pinAt("a", 0.0), pinAt("b", HALF_A_PIN))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    val target = group.cameraTarget(ZOOM, MAP_WIDTH_DP, MAP_HEIGHT_DP, MARGIN_DP)
    assertEquals(group.zoomToSeparate, target.zoom, ZOOM_TOLERANCE)
  }

  @Test
  fun aMapTooSmallToHoldTheGroupCloserStillZoomsToWhereItsPinsSeparate() {
    // As a short map in split screen: fitting the pins would mean zooming out, undoing the tap
    val pins = listOf(pinAt("a", 0.0), pinAt("b", CLOSE_DP), pinAt("c", FAR_DP))
    val group = groupPins(pins, ZOOM, null, PIN_DP).single()

    val narrow = 2 * MARGIN_DP + FAR_DP.toFloat() / 2
    assertEquals(
        group.zoomToSeparate,
        group.cameraTarget(ZOOM, narrow, MAP_HEIGHT_DP, MARGIN_DP).zoom,
        ZOOM_TOLERANCE,
    )
    // Nor does a map not laid out yet, with no room at all
    assertEquals(
        group.zoomToSeparate,
        group.cameraTarget(ZOOM, 0f, 0f, MARGIN_DP).zoom,
        ZOOM_TOLERANCE,
    )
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
    const val DP_TOLERANCE = 0.1
    const val DEGREES_TOLERANCE = 1e-9
    /** Two pins this close need a few steps in to separate. */
    const val CLOSE_DP = 4.0
    /** Still under a pin's width from the first pin, so in its group. */
    const val FAR_DP = 40.0
    /** A phone's map, in dp, and a marker's height kept free around the pins. */
    const val MAP_WIDTH_DP = 412f
    const val MAP_HEIGHT_DP = 800f
    const val MARGIN_DP = 54f
    /** The world is 256 dp wide at zoom 0, twice as wide each zoom step, and 360° around. */
    val DEGREES_PER_DP_AT_ZOOM = 360.0 / (256.0 * 2.0.pow(ZOOM.toDouble()))
  }
}
