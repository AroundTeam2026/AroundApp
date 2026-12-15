// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.assertDpEquals
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tests the map's round Locate button: when it shows, what a tap does, and its place. */
@RunWith(AndroidJUnit4::class)
class MapLocateButtonTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val here = Location(46.5220, 6.6330)
  private val moved = Location(46.2044, 6.1432)
  private val locations = FakeLocationRepository(here)
  private val viewModel =
      MapViewModel(
          locations,
          FakeQuestRepository(),
          FakeVenueRepository(),
          FakeConnectivityRepository(),
      )

  /** Shows the map as the app does, with its switch and chat button, unless [alone]. */
  private fun show(granted: Boolean = true, alone: Boolean = false, offline: Boolean = false) {
    val permissions = listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    if (granted) {
      shadowOf(ApplicationProvider.getApplicationContext<Application>())
          .grantPermissions(*permissions.toTypedArray())
    }
    val explorers =
        MapExplorers(
            NearbyExplorersViewModel(
                "me",
                locations,
                FakePresenceRepository(),
                FakeUserRepository(),
                FakeConnectivityRepository(),
                FakeDirectChatRepository(),
                FakeUserPictureRepository(),
            ),
            onChatStarted = {},
        )
    val dialog = PermissionDialog(permissions.associateWith { granted })
    compose.setContent {
      AroundAppTheme {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
          MapScreen(
              viewModel,
              onFocusQuest = { _, _ -> },
              onOpenQuest = { _, _ -> },
              explorers = explorers.takeUnless { alone },
              chats = MapChats(openCount = 2) {}.takeUnless { alone },
              showOfflineBanner = offline,
          )
        }
      }
    }
    compose.waitForIdle()
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  private fun bounds(tag: String) = node(tag).getBoundsInRoot()

  private fun DpRect.overlaps(other: DpRect) =
      left < other.right && other.left < right && top < other.bottom && other.top < bottom

  /** The button keeps its full size, inside the map, clear of everything else drawn on it. */
  private fun assertClearOfTheOthers() {
    val locate = bounds(C.Tag.MAP_LOCATE_BUTTON)
    assertDpEquals("width", 48.dp, locate.right - locate.left)
    assertDpEquals("height", 48.dp, locate.bottom - locate.top)
    listOf(
            C.Tag.OFFLINE_BANNER,
            C.Tag.MAP_MODE_SWITCH,
            C.Tag.MAP_CHATS_BUTTON,
            C.Tag.NEARBY_BUTTON,
        )
        .forEach { assertFalse("overlaps $it", locate.overlaps(bounds(it))) }
  }

  @Test
  fun withThePermissionItShowsAndSaysWhatItDoes() {
    show()

    compose
        .onNodeWithTag(C.Tag.MAP_LOCATE_BUTTON)
        .assertIsDisplayed()
        .assertHasClickAction()
        .assertContentDescriptionEquals(compose.activity.getString(R.string.use_my_location))
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
  }

  @Test
  fun withoutThePermissionItIsHidden() {
    show(granted = false)

    node(C.Tag.MAP_LOCATE_BUTTON).assertDoesNotExist()
  }

  @Test
  fun itShowsWithoutTheSwitchAndTheChatButton() {
    show(alone = true)

    node(C.Tag.MAP_LOCATE_BUTTON).assertIsDisplayed()
  }

  @Test
  fun tappingItFramesTheExplorerWhereTheyAreNow() {
    show()
    locations.location = moved

    node(C.Tag.MAP_LOCATE_BUTTON).performClick()
    compose.waitForIdle()

    assertEquals(
        moved.boundsWithin(MapViewModel.NEARBY_RADIUS_METERS),
        viewModel.uiState.value.areaToFrame,
    )
  }

  @Test
  fun tappingItWithoutAPositionSaysSo() {
    show()
    locations.location = null

    node(C.Tag.MAP_LOCATE_BUTTON).performClick()
    compose.waitForIdle()

    compose
        .onNodeWithText(compose.activity.getString(R.string.map_locate_failed))
        .assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w320dp-h640dp")
  fun itOverlapsNothingOnANarrowPhone() {
    show(offline = true)

    assertClearOfTheOthers()
  }

  @Test
  @Config(qualifiers = "w640dp-h320dp-land")
  fun itOverlapsNothingInLandscape() {
    show(offline = true)

    assertClearOfTheOthers()
  }
}
