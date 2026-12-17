// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import android.graphics.Point
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Tests what the map draws for each pin, and how a tap is matched against the pins and the open
 * card. The map itself only runs on a device, so these check what [QuestMarkers] hands it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuestMarkersTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val fox = testQuest(title = "Find the hidden fox")

  private val pin =
      VenuePin(
          key = "cafe",
          venueId = "cafe",
          venueName = "Café Lumen",
          location = Location(46.5220, 6.6330),
          icon = VenueAvatar.QuestFlag,
          avatar = VenueAvatar.Initials("CL"),
          featuredQuest = fox,
          otherQuestCount = 0,
          quests = listOf(fox),
          distanceMeters = null,
          areaRadiusMeters = 120,
      )

  private val neighbour = pin.copy(key = "bar", venueId = "bar")

  private fun hitTest(): QuestMarkerHitTest {
    lateinit var hits: QuestMarkerHitTest
    composeTestRule.setContent {
      hits = QuestMarkerHitTest(MarkerDefaults.style(), Density(1f), LayoutDirection.Ltr)
    }
    composeTestRule.waitForIdle()
    return hits
  }

  /** Each of [pins] alone, as the map draws pins that overlap none. */
  private fun singles(vararg pins: VenuePin): List<PinGroup> = pins.map { PinGroup(listOf(it)) }

  /** [QuestMarkerHitTest.find] on [pins], each alone: the pin it finds, if any. */
  private fun QuestMarkerHitTest.findPin(
      tap: Offset?,
      pins: List<VenuePin>,
      selectedKey: String?,
      sdkMarker: VenuePin? = null,
      project: ((VenuePin) -> Point)?,
  ): VenuePin? =
      find(
              tap,
              singles(*pins.toTypedArray()),
              selectedKey,
              sdkMarker?.let { PinGroup(listOf(it)) },
              project?.let { onePin -> { group: PinGroup -> onePin(group.pins.single()) } },
          )
          ?.pins
          ?.single()

  private fun project(candidate: VenuePin): Point =
      if (candidate == pin) Point(0, 0) else Point(NEIGHBOUR_ANCHOR_X, NEIGHBOUR_ANCHOR_Y)

  @Test
  fun closeFlagsUseThePaintedShapeAndTheVisibleStackOrder() {
    val hits = hitTest()
    val pins = listOf(pin, neighbour)

    // The neighbour's flag lies in the first bitmap's clear corner beside its pointer.
    assertEquals(neighbour, hits.findPin(NEIGHBOUR_FLAG, pins, null, project = ::project))
    // Here both pin bodies overlap, so the top pin owns the visible pixel.
    assertEquals(pin, hits.findPin(OVERLAPPING_FLAG_BODIES, pins, null, project = ::project))
    assertNull(hits.findPin(CLEAR_CORNER, pins, null, project = ::project))
  }

  @Test
  fun anOpenCardCoversThePinsOnlyWhereItsShapeIsPainted() {
    val hits = hitTest()
    val pins = listOf(pin, neighbour)
    hits.recordCardSize(pin.key, OPEN_CARD_SIZE)

    assertEquals(pin, hits.findPin(FLAG_UNDER_CARD_BODY, pins, pin.key, project = ::project))
    assertEquals(neighbour, hits.findPin(NEIGHBOUR_FLAG, pins, pin.key, project = ::project))
  }

  @Test
  fun activatingAMarkerWithoutATouchKeepsTheSdkSelection() {
    val hits = hitTest()
    val pins = listOf(pin, neighbour)

    assertEquals(neighbour, hits.findPin(null, pins, null, neighbour, ::project))
    assertNull(hits.findPin(null, pins, pin.key, project = ::project))
  }

  @Test
  fun theSdkSelectionStillWorksBeforeTheMapCanBeHitTested() {
    val hits = hitTest()
    val pins = listOf(pin, neighbour)

    assertEquals(pin, hits.findPin(NEIGHBOUR_FLAG, pins, null, pin, project = null))
  }

  @Test
  fun anOpenCardIsHitOnlyOnceItsSizeIsKnown() {
    val hits = hitTest()
    val pins = listOf(pin, neighbour)

    // Until the card is measured, a tap on it reaches the pin under it
    assertEquals(neighbour, hits.findPin(FLAG_UNDER_CARD_BODY, pins, pin.key, project = ::project))
    hits.recordCardSize(pin.key, OPEN_CARD_SIZE)
    assertEquals(pin, hits.findPin(FLAG_UNDER_CARD_BODY, pins, pin.key, project = ::project))
  }

  @Test
  fun withNoPinOpenEveryPinIsDrawnInListOrderFromTopToBottom() {
    val markers = markersFor(singles(pin, neighbour), selectedPinKey = null)

    assertEquals(listOf(false, false), markers.map { it.open })
    assertTrue(markers[0].zIndex > markers[1].zIndex)
  }

  // Bug #971: the open card is drawn over the map, so the map draws no marker for its pin
  @Test
  fun onlyThePinKeyedSelectedIsOpen() {
    val pins = singles(pin, neighbour)

    val (closed, open) = markersFor(pins, selectedPinKey = neighbour.key)
    assertEquals(listOf(pin), closed.group.pins)
    assertFalse(closed.open)
    assertEquals(listOf(neighbour), open.group.pins)
    assertTrue(open.open)
    // A selection that matches no pin opens none
    assertEquals(markersFor(pins, selectedPinKey = null), markersFor(pins, selectedPinKey = "gone"))
  }

  // #1025: the venue's picture, arriving after the pin is drawn, gets a new marker. The open card
  // is
  // drawn by Compose, so it shows the picture as it arrives (QuestCardOverlayTest)
  @Test
  fun aVenuesPictureArrivingReplacesItsPin() {
    val picture = VenueAvatar.Picture(ImageBitmap(1, 1))
    val pictured = pin.copy(icon = picture, avatar = picture)

    val before = markersFor(singles(pin), selectedPinKey = null).single()
    val after = markersFor(singles(pictured), selectedPinKey = null).single()
    assertNotEquals(before.key, after.key)
  }

  @Test
  fun theAreaIsACircleAtTheVenuesRealRadius() {
    lateinit var area: PinArea
    composeTestRule.setContent { area = pin.area(MarkerDefaults.style()) }

    assertEquals(LatLng(46.5220, 6.6330), area.center)
    assertEquals(120.0, area.radiusMeters, 0.0)
  }

  @Test
  fun theAreaTakesTheStylesColour() {
    lateinit var area: PinArea
    composeTestRule.setContent {
      val colors = MarkerDefaults.colors().copy(area = Color.Magenta)
      area = pin.area(MarkerDefaults.style(colors = colors))
    }

    assertEquals(Color.Magenta, area.fill)
  }

  @Test
  fun aPinTellsScreenReadersItsVenueAndQuest() {
    var description = ""
    composeTestRule.setContent { description = pin.description() }
    composeTestRule.waitForIdle()

    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(
        context.getString(R.string.map_pin_description, "Café Lumen", "Find the hidden fox"),
        description,
    )
  }

  // #1107: a group is one marker, drawn and hit like a pin, standing between its pins
  @Test
  fun aTapOnAGroupFindsTheGroupNotThePinsItHides() {
    val hits = hitTest()
    val group = PinGroup(listOf(pin, neighbour), zoomToSeparate = 18f)
    val project = { candidate: PinGroup ->
      if (candidate == group) Point(0, 0) else Point(NEIGHBOUR_ANCHOR_X, NEIGHBOUR_ANCHOR_Y)
    }

    assertEquals(group, hits.find(OVERLAPPING_FLAG_BODIES, listOf(group), null, project = project))
    assertNull(hits.find(CLEAR_CORNER, listOf(group), null, project = project))
    // Without a touch, the SDK's pick stands, as for a pin
    assertEquals(group, hits.find(null, listOf(group), null, group, project))
  }

  @Test
  fun aGroupIsNeverOpenAndGetsAMarkerOfItsOwn() {
    val group = PinGroup(listOf(pin, neighbour))

    val marker = markersFor(listOf(group), selectedPinKey = pin.key).single()
    assertFalse(marker.open)
    val alone = markersFor(singles(pin, neighbour), selectedPinKey = null).map { it.key }
    assertFalse(marker.key in alone)
    // A pin joining the group makes it a new marker, with the new count
    val third = pin.copy(key = "deli", venueId = "deli")
    assertNotEquals(
        marker.key,
        markersFor(listOf(PinGroup(listOf(pin, neighbour, third))), null).single().key,
    )
  }

  @Test
  fun aGroupStandsBetweenItsPins() {
    val far = neighbour.copy(location = Location(46.5240, 6.6350))

    val middle = PinGroup(listOf(pin, far)).location
    assertEquals(46.5230, middle.lat, DEGREES_TOLERANCE)
    assertEquals(6.6340, middle.lng, DEGREES_TOLERANCE)
    assertEquals(pin.location, PinGroup(listOf(pin)).location)
  }

  @Test
  fun aGroupTellsScreenReadersHowManyPlacesItHolds() {
    var description = ""
    composeTestRule.setContent { description = PinGroup(listOf(pin, neighbour)).description() }
    composeTestRule.waitForIdle()

    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(
        context.resources.getQuantityString(R.plurals.map_group_description, 2, 2),
        description,
    )
  }

  @Test
  fun aSinglePinsMarkerTellsScreenReadersItsVenueAndQuest() {
    var description = ""
    composeTestRule.setContent { description = PinGroup(listOf(pin)).description() }
    composeTestRule.waitForIdle()

    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(
        context.getString(R.string.map_pin_description, "Café Lumen", "Find the hidden fox"),
        description,
    )
  }

  private companion object {
    const val DEGREES_TOLERANCE = 1e-9
    // Offsets in pixels at density 1, relative to the café pointer at the origin.
    const val NEIGHBOUR_ANCHOR_X = 18
    const val NEIGHBOUR_ANCHOR_Y = 25
    val NEIGHBOUR_FLAG =
        Offset(
            NEIGHBOUR_ANCHOR_X.toFloat(),
            NEIGHBOUR_ANCHOR_Y -
                (MarkerDefaults.dimensions.pinDiameter / 2 +
                        MarkerDefaults.dimensions.pointerHeight)
                    .value,
        )
    val OVERLAPPING_FLAG_BODIES = Offset(10f, -20f)
    val CLEAR_CORNER = Offset(-20f, -5f)
    val FLAG_UNDER_CARD_BODY = Offset(18f, -14f)
    val OPEN_CARD_SIZE = IntSize(MarkerDefaults.dimensions.cardWidth.value.toInt(), 100)
  }
}
