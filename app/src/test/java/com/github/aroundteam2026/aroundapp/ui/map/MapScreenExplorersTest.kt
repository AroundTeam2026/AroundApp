// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Tests the map's Quests / Explorers switch, and what the Explorers mode changes on the map. */
@RunWith(AndroidJUnit4::class)
class MapScreenExplorersTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val here = Location(46.5220, 6.6330)
  private val mapViewModel =
      MapViewModel(
          FakeLocationRepository(here),
          ScriptedQuestRepository.of(MutableStateFlow(listOf(testQuest(venueId = "cafe")))),
          FakeVenueRepository(listOf(testVenue(id = "cafe", name = "Café Lumen"))),
          FakeConnectivityRepository(),
      )
  private val explorersViewModel =
      NearbyExplorersViewModel(
          explorerUid = "me",
          locationRepository = FakeLocationRepository(here),
          presenceRepository = FakePresenceRepository(),
          userRepository = FakeUserRepository(),
          connectivityRepository = FakeConnectivityRepository(),
      )
  private val explorers =
      MapExplorers(explorersViewModel, FakeUserPictureRepository(), onStartChat = {})

  private fun screen(withExplorers: Boolean) {
    val dialog =
        PermissionDialog(mapOf(ACCESS_FINE_LOCATION to true, ACCESS_COARSE_LOCATION to true))
    composeTestRule.setContent {
      AroundAppTheme {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
          MapScreen(
              mapViewModel,
              onFocusQuest = { _, _ -> },
              onOpenQuest = { _, _ -> },
              explorers = explorers.takeIf { withExplorers },
              showOfflineBanner = false,
          )
        }
      }
    }
  }

  /** Shows the map with the explorers' switch, the location permission granted. */
  private fun show(withExplorers: Boolean = true) {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    screen(withExplorers)
    composeTestRule.waitForIdle()
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun pickExplorers() {
    node(C.Tag.MAP_MODE_EXPLORERS).performClick()
    composeTestRule.waitForIdle()
  }

  private fun pickQuests() {
    node(C.Tag.MAP_MODE_QUESTS).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun withoutExplorersThereIsNoSwitchAndQuestsAreUnchanged() {
    show(withExplorers = false)

    node(C.Tag.MAP_MODE_SWITCH).assertDoesNotExist()
    node(C.Tag.NEARBY_BUTTON).assertIsDisplayed()
  }

  @Test
  fun theMapStartsInQuestsMode() {
    show()

    node(C.Tag.MAP_MODE_SWITCH).assertIsDisplayed()
    node(C.Tag.MAP_MODE_QUESTS).assertIsSelected()
    node(C.Tag.MAP_MODE_EXPLORERS).assertIsNotSelected()
    node(C.Tag.NEARBY_BUTTON).assertIsDisplayed()
  }

  @Test
  fun explorersModeHidesTheQuests() {
    show()

    pickExplorers()

    node(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
    node(C.Tag.NEARBY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun explorersModeHidesTheOpenNearbyQuests() {
    show()
    node(C.Tag.NEARBY_BUTTON).performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()

    pickExplorers()

    node(C.Tag.NEARBY_OVERLAY).assertDoesNotExist()
  }

  @Test
  fun backInExplorersModeLeavesTheHiddenNearbyQuestsOpen() {
    show()
    mapViewModel.onNearbyOpen()
    pickExplorers()

    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }

    assertTrue(mapViewModel.uiState.value.showsNearby)
  }

  @Test
  fun switchingBackToQuestsShowsTheNearbyQuestsAndFiltersAgain() {
    show()
    val filters = NearbyFilters(distance = DistanceFilter.entries.first { it.maxMeters != null })
    mapViewModel.onFiltersChange(filters)
    mapViewModel.onNearbyOpen()
    composeTestRule.waitForIdle()

    pickExplorers()
    pickQuests()

    node(C.Tag.MAP_MODE_QUESTS).assertIsSelected()
    node(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()
    assertEquals(filters, mapViewModel.uiState.value.filters)
  }

  @Test
  fun theModeSurvivesRotation() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val restoration = StateRestorationTester(composeTestRule)
    val dialog =
        PermissionDialog(mapOf(ACCESS_FINE_LOCATION to true, ACCESS_COARSE_LOCATION to true))
    restoration.setContent {
      AroundAppTheme {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
          MapScreen(
              mapViewModel,
              onFocusQuest = { _, _ -> },
              onOpenQuest = { _, _ -> },
              explorers = explorers,
              showOfflineBanner = false,
          )
        }
      }
    }
    pickExplorers()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.waitForIdle()

    node(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
    node(C.Tag.NEARBY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun withNoExplorerAroundExplorersModeSaysSo() {
    show()

    pickExplorers()

    node(C.Tag.EXPLORERS_EMPTY).assertIsDisplayed()
  }

  @Test
  fun questsModeDoesNotSayThereAreNoExplorers() {
    show()

    node(C.Tag.EXPLORERS_EMPTY).assertDoesNotExist()
  }
}
