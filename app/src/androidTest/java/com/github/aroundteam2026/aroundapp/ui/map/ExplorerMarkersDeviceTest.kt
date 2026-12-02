// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.google.maps.android.compose.CameraPositionState
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the Explorers mode on a device, where the Maps SDK draws the pins and reports their taps.
 */
@RunWith(AndroidJUnit4::class)
class ExplorerMarkersDeviceTest {

  @get:Rule
  val permissions: GrantPermissionRule =
      GrantPermissionRule.grant(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val here = Location(47.3769, 8.5417)
  /** Lena is a hundred metres or so north of the user. */
  private val lena = Location(here.lat + 0.0009, here.lng)
  private val camera = CameraPositionState()
  private val chats = CopyOnWriteArrayList<String>()

  private val explorersViewModel: NearbyExplorersViewModel
  private val mapViewModel =
      MapViewModel(
          HereRepository(),
          FakeQuestRepository(initialQuests = emptyList()),
          FakeVenueRepository(emptyList()),
          FakeConnectivityRepository(),
      )

  init {
    val presences = FakePresenceRepository()
    val users = FakeUserRepository()
    runBlocking {
      users.createUser(User("lena", "Lena M.", Role.EXPLORER, createdAt = 0L))
      presences.show("lena", lena, System.currentTimeMillis() + HOUR_MILLIS)
    }
    explorersViewModel =
        NearbyExplorersViewModel(
            "me",
            HereRepository(),
            presences,
            users,
            FakeConnectivityRepository(),
            FakeDirectChatRepository(),
        )
  }

  @Before
  fun showTheMapInExplorersMode() {
    composeTestRule.setContent {
      MapScreen(
          mapViewModel,
          camera,
          onFocusQuest = { _, _ -> },
          onOpenQuest = { _, _ -> },
          explorers =
              MapExplorers(
                  explorersViewModel,
                  FakeUserPictureRepository(),
                  onChatStarted = { chats += it },
              ),
          showOfflineBanner = false,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).performClick()
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      explorersViewModel.uiState.value.explorers.isNotEmpty() &&
          composeTestRule.runOnUiThread { camera.projection != null && !camera.isMoving }
    }
  }

  @Test
  fun tappingAnExplorersPinOpensTheirSheetAndStartChatOpensTheirChat() {
    val point = composeTestRule.runOnUiThread {
      camera.projection!!.toScreenLocation(lena.toLatLng())
    }
    val density = composeTestRule.activity.resources.displayMetrics.density
    // The pin is 62 dp high and its tip marks the explorer: its middle is a little above
    val tap = Offset(point.x.toFloat(), point.y - PIN_MIDDLE_DP * density)

    composeTestRule.onNodeWithTag(C.Tag.MAP).performTouchInput { click(tap) }

    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.EXPLORER_PROFILE_SHEET))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT).performClick()
    composeTestRule.waitUntil(MAP_TIMEOUT_MILLIS) { chats.isNotEmpty() }
    assertEquals(listOf(directChatId("me", "lena")), chats.toList())
  }

  @Test
  fun tappingBareMapOpensNoSheet() {
    val point = composeTestRule.runOnUiThread {
      camera.projection!!.toScreenLocation(lena.toLatLng())
    }
    val density = composeTestRule.activity.resources.displayMetrics.density
    // Well below the pin, which stands above its tip
    val tap = Offset(point.x.toFloat(), point.y + BARE_MAP_DP * density)

    composeTestRule.onNodeWithTag(C.Tag.MAP).performTouchInput { click(tap) }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  /** Always finds the user at [here]. */
  private inner class HereRepository : LocationRepository {
    override suspend fun currentLocation() = here

    override suspend fun currentPreciseLocation(): Location? = null
  }

  private companion object {
    const val HOUR_MILLIS = 60 * 60 * 1000L
    const val PIN_MIDDLE_DP = 26f
    const val BARE_MAP_DP = 120f
  }
}
