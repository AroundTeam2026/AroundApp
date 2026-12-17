// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.CameraPositionState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.hypot
import kotlin.math.log2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the quest markers on a device, where the Maps SDK draws them and reports their taps. */
@RunWith(AndroidJUnit4::class)
class QuestMarkersDeviceTest {

  @get:Rule
  val permissions: GrantPermissionRule =
      GrantPermissionRule.grant(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val here = Location(47.3769, 8.5417)
  /** The venues [quest] placed, by id. */
  private val venues = mutableMapOf<String, Venue>()
  // Venues of the test's own, in Zürich: the demo data's are in Lausanne
  private val cafe = quest("cafe", "Café Zürich", here)
  // A few kilometres southeast: the café's open card grows upwards and covers most of the width,
  // so a pin beside the café would be under it
  private val bar = quest("bar", "Bar Zürich", Location(47.3499, 8.5700))
  private val geneva = quest("geneva", "Atelier Genève", Location(46.2044, 6.1432))

  private val viewModel =
      MapViewModel(
          object : LocationRepository {
            override suspend fun currentLocation() = here

            override suspend fun currentPreciseLocation(): Location? = null
          },
          FakeQuestRepository(initialQuests = listOf(cafe, bar, geneva)),
          FakeVenueRepository(venues.values.toList()),
          FakeConnectivityRepository(),
      )
  private val camera = CameraPositionState()
  // Written on the main thread, read on the test thread
  private val opened = CopyOnWriteArrayList<Pair<String, String>>()
  /** The map's height, or null for the whole screen; tests change it to resize the map. */
  private var mapHeight by mutableStateOf<Dp?>(null)

  private val state
    get() = composeTestRule.runOnUiThread { viewModel.uiState.value }

  @Before
  fun showTheMapAroundHere() {
    composeTestRule.setContent {
      val height = mapHeight
      Box(if (height == null) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(height)) {
        MapScreen(
            viewModel,
            camera,
            onFocusQuest = { id, questId -> opened += id to questId },
            onOpenQuest = { _, _ -> },
        )
      }
    }
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule.runOnUiThread { camera.position.target.isNear(here) && !camera.isMoving }
    }
  }

  private fun awaitPins(vararg venueIds: String) {
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      state.pins.map { it.venueId }.toSet() == venueIds.toSet()
    }
  }

  /** Waits for the card of [venueId] to be open, or for none to be when null. */
  private fun awaitSelected(venueId: String?) {
    try {
      composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) { state.selectedPinKey == venueId }
    } catch (e: Throwable) {
      val pins = state.pins.map { it.venueId to screenPoint(it.location) }
      throw AssertionError(
          "Expected $venueId open, got ${state.selectedPinKey}; opened $opened; pins at $pins",
          e,
      )
    }
  }

  private fun screenPoint(location: Location) = composeTestRule.runOnUiThread {
    camera.projection!!.toScreenLocation(location.toLatLng())
  }

  /** Where on the map [dpAbove] above [location] is. */
  private fun pointAbove(location: Location, dpAbove: Float): Offset {
    val point = screenPoint(location)
    val density = composeTestRule.activity.resources.displayMetrics.density
    return Offset(point.x.toFloat(), point.y - dpAbove * density)
  }

  /** Taps the map [dpAbove] above where [location] is on screen. */
  private fun tapAbove(location: Location, dpAbove: Float) {
    val point = pointAbove(location, dpAbove)
    composeTestRule.onNodeWithTag(C.Tag.MAP).performTouchInput { click(point) }
  }

  /** Taps an open card just above its pointer. */
  private fun tapCard(quest: Quest) {
    tapAbove(quest.location(), (MarkerDefaults.dimensions.pointerHeight.value + 16f))
  }

  /** Taps the middle of [quest]'s round pin, which stands on its location, until its card opens. */
  private fun openCard(quest: Quest) {
    val dimensions = MarkerDefaults.dimensions
    val pin =
        pointAbove(quest.location(), (dimensions.pointerHeight + dimensions.pinDiameter / 2).value)
    composeTestRule.tapMapUntil(C.Tag.MAP, { pin }) { state.selectedPinKey == quest.venueId }
    awaitSelected(quest.venueId)
  }

  @Test
  fun onlyVenuesOnScreenGetAPin() {
    // Geneva's venue is far out of the 5 km around here
    awaitPins("cafe", "bar")
  }

  @Test
  fun tappingAPinOpensItsCard() {
    openCard(cafe)

    assertEquals("cafe", state.selectedPinKey)
  }

  @Test
  fun tappingTheVisibleFlagInOverlappingMarkerBoundsOpensItsQuest() {
    awaitPins(cafe.venueId, bar.venueId)
    openCard(cafe)
    val dimensions = MarkerDefaults.dimensions
    val density = composeTestRule.activity.resources.displayMetrics.density
    val separation = (dimensions.pinDiameter / 2 + dimensions.pointerHeight / 3).value * density
    val currentSeparation = screenPoint(bar.location()).y - screenPoint(cafe.location()).y
    composeTestRule.runOnUiThread {
      val zoom = camera.position.zoom + log2(separation / currentSeparation)
      camera.move(CameraUpdateFactory.newLatLngZoom(here.toLatLng(), zoom))
    }
    awaitPins(cafe.venueId, bar.venueId)

    val flag =
        pointAbove(bar.location(), (dimensions.pinDiameter / 2 + dimensions.pointerHeight).value)
    val cafePoint = screenPoint(cafe.location())
    val fromCafeX = flag.x - cafePoint.x
    val aboveCafe = cafePoint.y - flag.y
    // The bar's flag centre falls in the café bitmap, beside its painted pointer.
    assertTrue(
        fromCafeX in
            (dimensions.pointerWidth.value * density / 2)..(dimensions.pinDiameter.value * density /
                    2)
    )
    assertTrue(aboveCafe in 0f..(dimensions.pointerHeight.value * density))

    assertEquals(cafe.venueId, state.selectedPinKey)
    composeTestRule.tapMapUntil(C.Tag.MAP, { flag }) {
      state.selectedPinKey != cafe.venueId || opened.isNotEmpty()
    }
    assertEquals(bar.venueId, state.selectedPinKey)
    assertTrue(opened.isEmpty())
    tapCard(bar)
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) { opened.isNotEmpty() }
    assertEquals(listOf(bar.venueId to bar.id), opened)
  }

  // #1107: pins that overlap show as one marker, which zooms in until they stand apart
  @Test
  fun tappingAGroupZoomsInUntilItsPinsSeparate() {
    awaitPins(cafe.venueId, bar.venueId)
    val dimensions = MarkerDefaults.dimensions
    val density = composeTestRule.activity.resources.displayMetrics.density
    val pinWidth = dimensions.pinDiameter.value * density
    val middle =
        Location(
            (cafe.location().lat + bar.location().lat) / 2,
            (cafe.location().lng + bar.location().lng) / 2,
        )
    // Zoomed out until the café and the bar, 3 km apart, stand half a pin from each other
    val grouped = composeTestRule.runOnUiThread {
      val zoom = camera.position.zoom + log2(pinWidth / 2 / pinsApart())
      camera.move(CameraUpdateFactory.newLatLngZoom(middle.toLatLng(), zoom))
      zoom
    }
    awaitPins(cafe.venueId, bar.venueId)
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule.runOnUiThread { !camera.isMoving }
    }

    // The group's pin stands between them; a tap zooms one step in, so they are a pin apart. Taps
    // stop once the zoom starts: a touch stops the camera, which on a slow emulator would keep
    // restarting the zoom until the test times out
    val group = pointAbove(middle, (dimensions.pointerHeight + dimensions.pinDiameter / 2).value)
    composeTestRule.tapMapUntil(C.Tag.MAP, { group }) {
      composeTestRule.runOnUiThread { camera.isMoving || camera.position.zoom > grouped + 1 }
    }
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule.runOnUiThread { camera.position.zoom > grouped + 1 && !camera.isMoving }
    }

    assertTrue(composeTestRule.runOnUiThread { pinsApart() } >= pinWidth)
    assertEquals(null, state.selectedPinKey)
    // Apart, each pin opens its own card again
    openCard(bar)
  }

  /** How far apart the café's and the bar's pins stand on screen, in pixels. */
  private fun pinsApart(): Float {
    val projection = checkNotNull(camera.projection)
    val cafePoint = projection.toScreenLocation(cafe.location().toLatLng())
    val barPoint = projection.toScreenLocation(bar.location().toLatLng())
    return hypot((barPoint.x - cafePoint.x).toFloat(), (barPoint.y - cafePoint.y).toFloat())
  }

  @Test
  fun tappingAPinLeavesTheCameraWhereItIs() {
    // The Maps SDK moves the camera to a tapped marker unless the tap is handled; the bar is 3 km
    // from where the camera is
    openCard(bar)
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule.runOnUiThread { !camera.isMoving }
    }

    val target = composeTestRule.runOnUiThread { camera.position.target }
    assertTrue("The camera moved to $target", target.isNear(here))
  }

  @Test
  fun tappingAnotherPinSwitchesTheCard() {
    openCard(cafe)

    openCard(bar)

    assertEquals("bar", state.selectedPinKey)
  }

  @Test
  fun tappingTheCardOpensTheVenuePage() {
    openCard(cafe)

    tapCard(cafe)

    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) { opened.isNotEmpty() }
    // The card passes its quest, which the venue page scrolls to
    assertEquals(listOf("cafe" to cafe.id), opened)
  }

  @Test
  fun tappingAPinDoesNotOpenTheVenuePage() {
    openCard(cafe)
    composeTestRule.waitForIdle()

    assertTrue(opened.isEmpty())
  }

  // Bug #971: the card is drawn over the map, so it must move with its pin
  @Test
  fun theCardStaysOnItsPinWhenTheMapMoves() {
    openCard(cafe)
    val before = screenPoint(cafe.location())

    // The café moves 200 pixels down the screen, with the card still on it
    composeTestRule.runOnUiThread { camera.move(CameraUpdateFactory.scrollBy(0f, -200f)) }
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule.runOnUiThread { !camera.isMoving } && screenPoint(cafe.location()) != before
    }
    composeTestRule.waitForIdle()

    val card = composeTestRule.onNodeWithTag(C.Tag.QUEST_CARD).fetchSemanticsNode()
    val pin = screenPoint(cafe.location())
    assertEquals(pin.x.toFloat(), card.positionInRoot.x + card.size.width / 2f, 1f)
    assertEquals(pin.y.toFloat(), card.positionInRoot.y + card.size.height, 1f)
  }

  @Test
  fun tappingTheMapClosesTheCard() {
    openCard(cafe)

    // About 3 km south-west of here: below the card, beside the bar, clear of the map's buttons
    tapAbove(Location(47.3500, 8.5000), 0f)

    awaitSelected(null)
  }

  @Test
  fun panningToAnotherCityShowsItsVenues() {
    composeTestRule.runOnUiThread {
      camera.move(CameraUpdateFactory.newLatLngZoom(geneva.location().toLatLng(), 13f))
    }

    awaitPins("geneva")
  }

  @Test
  fun growingTheMapShowsTheVenuesThatCameIntoView() {
    // As in split-screen: the map grows but its camera stays put, so only its size changes.
    // At this zoom a short map shows about 1 km north and south of the café, a tall one about 5
    composeTestRule.runOnUiThread { mapHeight = 120.dp }
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread {
      camera.move(CameraUpdateFactory.newLatLngZoom(here.toLatLng(), 12.5f))
    }
    awaitPins("cafe")

    composeTestRule.runOnUiThread { mapHeight = null }

    awaitPins("cafe", "bar")
  }

  /** Where [Quest]'s venue, and so its pin, is. */
  private fun Quest.location() = checkNotNull(venues.getValue(venueId).location)

  /** A quest of a venue named [venueName] at [location], which it adds to [venues]. */
  private fun quest(venueId: String, venueName: String, location: Location): Quest {
    venues[venueId] =
        Venue(venueId, venueName, location, radiusMeters = 50, address = null, createdAt = 0L)
    return Quest(
        id = "$venueId-quest",
        venueId = venueId,
        radiusMeters = 50,
        title = "Order the secret menu",
        description = "Description",
        requirements = "Requirements",
        proofType = ProofType.PHOTO,
        reward = Reward.Other("Free coffee"),
        status = QuestStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )
  }
}
