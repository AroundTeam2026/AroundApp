// Portions of this code were generated with the help of Claude
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.graphics.Point
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Tests the open card drawn over a stand-in for the map, which records the taps it gets. */
@RunWith(AndroidJUnit4::class)
class QuestCardOverlayTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val fox = testQuest(title = "Find the hidden fox")

  private var pin by
      mutableStateOf(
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
      )

  /** Where the venue is on the map, as the camera's projection would say. */
  private var anchor by mutableStateOf<Point?>(FIRST_ANCHOR)
  private val sizes = mutableListOf<Pair<String, IntSize>>()
  private var opened = 0
  private var mapTap: Offset? = null

  @Before
  fun showTheCardOverTheMap() {
    composeTestRule.setContent {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { mapTap = it } })
        QuestCardOverlay(
            pin,
            anchor = { anchor },
            style = MarkerDefaults.style(),
            onCardSize = { key, size -> sizes += key to size },
            onOpen = { opened++ },
        )
      }
    }
  }

  private fun card() = composeTestRule.onNodeWithTag(C.Tag.QUEST_CARD)

  // #1025: the venue's picture can arrive while its card is open
  // Native graphics: the legacy ones can't draw a picture
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Test
  fun theCardShowsTheVenuesPictureOnceItArrives() {
    val pictureNode =
        composeTestRule.onNodeWithTag(C.Tag.VENUE_PICTURE_AVATAR, useUnmergedTree = true)
    pictureNode.assertDoesNotExist()

    val picture = VenueAvatar.Picture(ImageBitmap(1, 1))
    pin = pin.copy(icon = picture, avatar = picture)

    pictureNode.assertIsDisplayed()
  }

  /** The middle of the card's bottom edge, where its pointer's tip is, in the map's pixels. */
  private fun pointerTip(): Offset {
    val node = card().fetchSemanticsNode()
    return Offset(
        node.positionInRoot.x + node.size.width / 2f,
        node.positionInRoot.y + node.size.height,
    )
  }

  private fun assertTipOn(expected: Point) {
    val tip = pointerTip()
    assertEquals(expected.x.toFloat(), tip.x, 0.5f)
    assertEquals(expected.y.toFloat(), tip.y, 0f)
  }

  @Test
  fun theCardsPointerStandsOnTheVenue() {
    assertTipOn(FIRST_ANCHOR)
  }

  // Bug #971: as the camera moves, the card moves with the venue
  @Test
  fun theCardFollowsTheVenueAsTheMapMoves() {
    anchor = SECOND_ANCHOR
    composeTestRule.waitForIdle()

    assertTipOn(SECOND_ANCHOR)
  }

  @Test
  fun theCardIsNotShownUntilTheMapCanPlaceIt() {
    anchor = null

    card().assertIsNotDisplayed()
  }

  @Test
  fun theCardReportsItsSizeForTheHitTest() {
    composeTestRule.waitForIdle()

    assertEquals(pin.key to card().fetchSemanticsNode().size, sizes.last())
  }

  @Test
  fun aTapOnTheCardReachesTheMapUnderneath() {
    val center = card().fetchSemanticsNode().boundsInRoot.center

    card().performTouchInput { click() }
    composeTestRule.waitForIdle()

    // The map's hit test then decides that the tap opens the venue
    val tap = checkNotNull(mapTap)
    assertTrue("Tapped $tap, not $center", (tap - center).getDistance() < 1f)
    assertEquals(0, opened)
  }

  @Test
  fun screenReadersOpenTheVenueFromTheCard() {
    card().assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)

    assertEquals(1, opened)
  }

  private companion object {
    // Inside Robolectric's default 320 × 470 screen, with room for the whole card above them
    val FIRST_ANCHOR = Point(160, 300)
    val SECOND_ANCHOR = Point(170, 420)
  }
}
