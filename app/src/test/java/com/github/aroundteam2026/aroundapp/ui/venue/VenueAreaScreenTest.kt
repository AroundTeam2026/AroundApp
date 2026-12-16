// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venue

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchResult
import com.github.aroundteam2026.aroundapp.model.address.AddressSuggestion
import com.github.aroundteam2026.aroundapp.model.address.FakeAddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueLimits.DEFAULT_RADIUS_METERS
import com.github.aroundteam2026.aroundapp.model.venue.VenueLimits.MAX_RADIUS_METERS
import com.github.aroundteam2026.aroundapp.model.venue.VenueLimits.MIN_RADIUS_METERS
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.assertDpEquals
import com.github.aroundteam2026.aroundapp.ui.map.rememberDraggableMarker
import com.github.aroundteam2026.aroundapp.ui.map.reportDrops
import com.github.aroundteam2026.aroundapp.ui.map.toLatLng
import com.github.aroundteam2026.aroundapp.ui.venue.AddressSearchController.Companion.SEARCH_DELAY_MILLIS
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.MarkerState
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class VenueAreaScreenTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val entrance = Location(46.5191, 6.6335)
  private val elsewhere = Location(46.5210, 6.6300)

  private val bourg =
      AddressSuggestion("Rue de Bourg 12", "1003 Lausanne", Location(46.5199, 6.6346))

  private val locations = FakeLocationRepository(Location(47.3769, 8.5417))
  private val addresses = FakeAddressSearchRepository { AddressSearchResult.Found(listOf(bourg)) }
  private val viewModel = VenueAreaViewModel("venue", FakeVenueRepository(), locations, addresses)

  // The Maps SDK can't drag a marker in a unit test, so these drive the state a marker exposes
  private var dragging by mutableStateOf(false)
  private var position by mutableStateOf(entrance.toLatLng())
  private val drops = mutableListOf<Location>()

  private fun show() {
    composeTestRule.setContent {
      VenueAreaScreen("venue", onSaved = {}, onBack = {}, viewModel = viewModel)
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun theAddressFieldFloatsAtTheTopOfTheMap() {
    show()

    val map = composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_MAP).getBoundsInRoot()
    val field =
        composeTestRule
            .onNodeWithTag(C.Tag.VENUE_ADDRESS_FIELD_BOX, useUnmergedTree = true)
            .getBoundsInRoot()
    assertDpEquals("left margin", map.left + 16.dp, field.left)
    assertDpEquals("right margin", map.right - 16.dp, field.right)
    assertDpEquals("top margin", map.top + 12.dp, field.top)
  }

  @Test
  fun searchingThenPickingAnAddressPlacesTheMarkerThere() {
    show()

    composeTestRule.onNodeWithTag(C.Tag.VENUE_ADDRESS_FIELD).performTextInput("Rue de Bourg")
    // The search waits for typing to pause
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SEARCH_DELAY_MILLIS + 50))
    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithTag(C.Tag.VENUE_ADDRESS_RESULT)[0].performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("Rue de Bourg"), addresses.searches.map { it.query })
    assertEquals(bourg.location, viewModel.uiState.value.marker)
    assertEquals("Rue de Bourg 12, 1003 Lausanne", viewModel.uiState.value.address)
    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_ADDRESS_FIELD)
        .assertTextEquals("Rue de Bourg 12, 1003 Lausanne")
    composeTestRule.onNodeWithTag(C.Tag.VENUE_ADDRESS_RESULTS).assertDoesNotExist()
  }

  @Test
  fun clearingTheFieldEmptiesIt() {
    show()
    composeTestRule.onNodeWithTag(C.Tag.VENUE_ADDRESS_FIELD).performTextInput("Rue")

    composeTestRule.onNodeWithContentDescription("Clear search").performClick()

    // Its text then is the placeholder alone, which TalkBack reads as a hint
    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_ADDRESS_FIELD)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        .assertTextEquals("Search for your address", includeEditableText = false)
    assertEquals("", viewModel.addressQuery)
  }

  @Test
  fun theSliderIsBoundedByTheLimits() {
    show()

    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_AREA_SLIDER)
        .assertRangeInfoEquals(
            ProgressBarRangeInfo(
                DEFAULT_RADIUS_METERS.toFloat(),
                MIN_RADIUS_METERS.toFloat()..MAX_RADIUS_METERS.toFloat(),
            )
        )
  }

  @Test
  fun movingTheSliderSetsAndShowsTheRadiusInWholeMeters() {
    show()

    composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_SLIDER).performSemanticsAction(
        SemanticsActions.SetProgress
    ) {
      it(120.6f)
    }

    assertEquals(121, viewModel.uiState.value.radiusMeters)
    composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_RADIUS).assertTextEquals("121 m")
    // TalkBack reads the radius in meters, not as a percentage of the slider
    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_AREA_SLIDER)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "121 m"))
  }

  @Test
  fun theSliderIsNamedForTalkBack() {
    show()

    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_AREA_SLIDER)
        .assertContentDescriptionEquals(
            composeTestRule.activity.getString(R.string.venue_area_radius)
        )
  }

  @Test
  fun aTapCountsOnlyOnTheVisibleMap() {
    val visible = LatLngBounds(LatLng(47.375, 8.539), LatLng(47.379, 8.544))

    assertTrue(isOnVisibleMap(LatLng(47.377, 8.541), visible))
    // Where a tap lands while the map still reports taps against its starting view
    assertFalse(isOnVisibleMap(LatLng(49.738, -95.993), visible))
  }

  @Test
  fun aTapBeforeTheMapExistsIsIgnored() {
    assertFalse(isOnVisibleMap(LatLng(47.377, 8.541), visible = null))
  }

  @Test
  fun withoutThePermissionUseMyLocationIsHidden() {
    show()

    composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_USE_MY_LOCATION).assertDoesNotExist()
    assertEquals(0, locations.calls)
  }

  @Test
  fun withThePermissionUseMyLocationLocatesTheDevice() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    show()
    // Opening the screen with the permission already locates the device once
    assertEquals(1, locations.calls)

    // TalkBack announces it as a button
    composeTestRule
        .onNodeWithTag(C.Tag.VENUE_AREA_USE_MY_LOCATION)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_USE_MY_LOCATION).performClick()
    composeTestRule.waitForIdle()

    assertEquals(2, locations.calls)
  }

  @Test
  fun theAppsLocationShowsUseMyLocationWithThePermission() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val withAppLocation =
        VenueAreaViewModel(
            "venue",
            FakeVenueRepository(),
            LocationRepositoryProvider.repository(application),
            addresses,
        )

    composeTestRule.setContent {
      VenueAreaScreen("venue", onSaved = {}, onBack = {}, viewModel = withAppLocation)
    }

    composeTestRule.onNodeWithTag(C.Tag.VENUE_AREA_USE_MY_LOCATION).assertIsDisplayed()
  }

  @Test
  fun theMarkerMovesToANewLocation() {
    var location by mutableStateOf(entrance)
    lateinit var marker: MarkerState
    composeTestRule.setContent { marker = rememberDraggableMarker(location) {} }
    composeTestRule.waitForIdle()
    assertEquals(entrance.toLatLng(), marker.position)

    location = elsewhere
    composeTestRule.waitForIdle()

    assertEquals(elsewhere.toLatLng(), marker.position)
  }

  /** Applies the state changes, so the flow reading them sees them, and lets it react. */
  private fun TestScope.settle() {
    Snapshot.sendApplyNotifications()
    runCurrent()
  }

  /** Starts a drag, moves the marker to [to], then drops it, as the Maps SDK reports a drag. */
  private fun TestScope.drag(to: Location) {
    dragging = true
    settle()
    position = to.toLatLng()
    settle()
    dragging = false
    settle()
  }

  @Test
  fun eachDragIsReported() = runTest {
    backgroundScope.launch { reportDrops({ dragging }, { position }, drops::add) }
    runCurrent()

    drag(to = elsewhere)
    drag(to = entrance)

    assertEquals(listOf(elsewhere, entrance), drops)
  }

  // The Maps SDK can't drag a marker in a test, so this sets the drag state it reports after a
  // real drag: started, moved, then ended
  @Test
  fun aDraggedMarkerReportsWhereItWasDropped() {
    lateinit var marker: MarkerState
    composeTestRule.setContent { marker = rememberDraggableMarker(entrance) { drops += it } }
    composeTestRule.runOnIdle { marker.setDragging(true) }

    composeTestRule.runOnIdle {
      marker.position = elsewhere.toLatLng()
      marker.setDragging(false)
    }
    composeTestRule.waitForIdle()

    assertEquals(listOf(elsewhere), drops)
  }

  /**
   * Sets whether this marker is being dragged, as the Maps SDK does. maps-compose keeps the setter
   * internal, so this reaches it by its compiled name, which can change when maps-compose is
   * upgraded.
   */
  private fun MarkerState.setDragging(dragging: Boolean) {
    MarkerState::class
        .java
        .getMethod("setDragging\$maps_compose_release", Boolean::class.javaPrimitiveType)
        .invoke(this, dragging)
  }
}
