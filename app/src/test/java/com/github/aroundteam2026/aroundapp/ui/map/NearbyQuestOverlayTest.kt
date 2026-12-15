// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeWithVelocity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.assertDpEquals
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.VERY_NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests pulling the nearby quests sheet up and back down, alone over a screen-sized area, as the
 * map shows it.
 */
@RunWith(AndroidJUnit4::class)
class NearbyQuestOverlayTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  private var closed = 0

  /** How far under the top the pulled-up sheet stops; a test may change it while it is shown. */
  private var pulledUpTop by mutableStateOf(PULLED_UP_TOP)

  /** The area's height, or null to fill the screen; a test may change it while it is shown. */
  private var areaHeight by mutableStateOf<Dp?>(null)

  /** Where accepting each quest stands; null shows no "Accept quest". */
  private var acceptState: NearbyAcceptUiState? = null

  /**
   * Shows the overlay with [QUEST_COUNT] quests, enough for the list to scroll pulled up, stopping
   * [pulledUpTop] under the top.
   */
  private fun show(restoration: StateRestorationTester? = null) {
    val content: @Composable () -> Unit = {
      BoxWithConstraints(
          Modifier.testTag(AREA)
              .then(areaHeight?.let { Modifier.height(it) } ?: Modifier)
              .fillMaxSize()
      ) {
        NearbyQuestOverlay(
            nearbyQuests(QUEST_COUNT),
            locationOn = true,
            onOpenQuest = {},
            onShowOnMap = {},
            onClose = { closed++ },
            filters = NearbyFilters(),
            onFiltersChange = {},
            pulledUpTop = pulledUpTop,
            // As the map works it out
            short = maxHeight < SHORT_MAP_HEIGHT,
            acceptState = acceptState,
        )
      }
    }
    if (restoration != null) restoration.setContent(content)
    else composeTestRule.setContent(content)
    composeTestRule.waitForIdle()
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun top(tag: String): Dp = node(tag).getBoundsInRoot().top

  /** Drags the grabber up slowly, well past where the sheet stops, and lets go. */
  private fun pullUp() {
    node(C.Tag.NEARBY_GRABBER).performTouchInput {
      swipe(center, center - Offset(0f, LONG_DRAG.toPx()), durationMillis = SLOW_DRAG_MS)
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun aLongDragUpDocksTheSheetUnderTheTopAcrossTheWidthAndNoFurther() {
    show()

    pullUp()

    val sheet = node(C.Tag.NEARBY_OVERLAY).getBoundsInRoot()
    val area = node(AREA).getBoundsInRoot()
    assertDpEquals("top", PULLED_UP_TOP, sheet.top)
    assertDpEquals("left", area.left, sheet.left)
    assertDpEquals("right", area.right, sheet.right)
    assertDpEquals("bottom", area.bottom, sheet.bottom)
    node(C.Tag.NEARBY_SCRIM).assertIsDisplayed()
  }

  // The map passes a lower stop when its banners reach further down than Figma's
  @Test
  fun aLowerStopIsWhereThePulledUpSheetStops() {
    pulledUpTop = LOWER_STOP
    show()

    pullUp()

    assertDpEquals("top", LOWER_STOP, top(C.Tag.NEARBY_OVERLAY))
  }

  // As when a banner shows up on the map while the sheet is pulled up
  @Test
  fun aStopThatMovesWhilePulledUpTakesTheSheetWithIt() {
    show()
    pullUp()

    pulledUpTop = LOWER_STOP
    composeTestRule.waitForIdle()

    assertDpEquals("top", LOWER_STOP, top(C.Tag.NEARBY_OVERLAY))
  }

  // Its travel must end at the lower stop too, or the first part of a drag down wouldn't move it
  @Test
  fun aDragDownFromALowerStopMovesTheSheetRightAway() {
    pulledUpTop = LOWER_STOP
    show()
    pullUp()

    node(C.Tag.NEARBY_GRABBER).performTouchInput {
      down(center)
      repeat(STEPS) { moveBy(Offset(0f, SHORT_DRAG.toPx() / STEPS)) }
    }
    composeTestRule.waitForIdle()

    // Still under the finger; the touch slop takes a few dp of the drag, so half is enough
    val sheetTop = top(C.Tag.NEARBY_OVERLAY)
    node(C.Tag.NEARBY_GRABBER).performTouchInput { up() }
    assertTrue("the sheet went to $sheetTop", sheetTop > LOWER_STOP + SHORT_DRAG / 2)
  }

  @Test
  fun openingTheFiltersPulledUpKeepsTheSheetAtItsStop() {
    show()
    pullUp()

    openFilters()

    assertDpEquals("top", PULLED_UP_TOP, top(C.Tag.NEARBY_OVERLAY))
  }

  @Test
  fun openingTheFiltersPulledUpKeepsTheSheetAtALowerStop() {
    pulledUpTop = LOWER_STOP
    show()
    pullUp()

    openFilters()

    assertDpEquals("top", LOWER_STOP, top(C.Tag.NEARBY_OVERLAY))
  }

  /** Opens the filters, which makes the sheet's content taller. */
  private fun openFilters() {
    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.map_nearby_filters))
        .performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.NEARBY_FILTERS).assertIsDisplayed()
  }

  // Rounding could leave it a hair above rest, where the invisible dim takes the map's touches
  @Test
  fun aDragDownPastRestLeavesTheSheetExactlyAtRest() {
    // Without the snap, these leave it at 2.98e-8, as on the reviewer's repro
    val motion = SheetMotion(pulled = 1f).apply { reach = 600f }

    motion.drag(310f)
    motion.drag(5_000f)

    assertEquals(0f, motion.pulled)
  }

  @Test
  fun aDragUpPastItsStopLeavesTheSheetExactlyPulledUp() {
    // Without the snap, these leave it at 0.99999988
    val motion = SheetMotion(pulled = 0f).apply { reach = 700f }

    motion.drag(-180f)
    motion.drag(-5_000f)

    assertEquals(1f, motion.pulled)
  }

  @Test
  fun talkBackPullsTheSheetUpAndBackWithTheGrabbersActions() {
    show()
    val restTop = top(C.Tag.NEARBY_OVERLAY)

    node(C.Tag.NEARBY_GRABBER).performSemanticsAction(SemanticsActions.Expand)
    composeTestRule.waitForIdle()
    assertDpEquals("pulled up", PULLED_UP_TOP, top(C.Tag.NEARBY_OVERLAY))

    node(C.Tag.NEARBY_GRABBER).performSemanticsAction(SemanticsActions.Collapse)
    composeTestRule.waitForIdle()
    assertDpEquals("at rest", restTop, top(C.Tag.NEARBY_OVERLAY))
    node(C.Tag.NEARBY_SCRIM).assertDoesNotExist()
  }

  @Test
  fun aDragUpOnTheListGrowsTheSheetBeforeTheListScrolls() {
    show()
    val restTop = top(C.Tag.NEARBY_OVERLAY)

    node(C.Tag.NEARBY_LIST).performTouchInput {
      down(center)
      repeat(STEPS) { moveBy(Offset(0f, -SHORT_DRAG.toPx() / STEPS)) }
    }
    composeTestRule.waitForIdle()

    // Still under the finger, the sheet has moved up with it and the list hasn't scrolled
    val sheetTop = top(C.Tag.NEARBY_OVERLAY)
    val listScrolled = node(C.Tag.NEARBY_LIST).scrolled()
    node(C.Tag.NEARBY_LIST).performTouchInput { up() }
    assertTrue("the sheet went from $restTop to $sheetTop", sheetTop < restTop)
    assertEquals(0f, listScrolled)
  }

  @Test
  fun aDragUpOnAPulledUpListScrollsIt() {
    show()
    pullUp()

    node(C.Tag.NEARBY_LIST).performTouchInput {
      down(center)
      repeat(STEPS) { moveBy(Offset(0f, -SHORT_DRAG.toPx() / STEPS)) }
    }
    composeTestRule.waitForIdle()

    // Still under the finger, the list has scrolled while the sheet stays pulled up
    val sheetTop = top(C.Tag.NEARBY_OVERLAY)
    val listScrolled = node(C.Tag.NEARBY_LIST).scrolled()
    node(C.Tag.NEARBY_LIST).performTouchInput { up() }
    assertDpEquals("sheet", PULLED_UP_TOP, sheetTop)
    assertTrue("the list scrolled by $listScrolled", listScrolled > 0f)
  }

  @Test
  fun aDragDownOnAScrolledPulledUpListScrollsItBackBeforeTheSheetShrinks() {
    show()
    pullUp()
    node(C.Tag.NEARBY_LIST).performScrollToIndex(QUEST_COUNT - 1)
    composeTestRule.waitForIdle()
    val listScrolled = node(C.Tag.NEARBY_LIST).scrolled()

    node(C.Tag.NEARBY_LIST).performTouchInput {
      down(center)
      repeat(STEPS) { moveBy(Offset(0f, SHORT_DRAG.toPx() / STEPS)) }
    }
    composeTestRule.waitForIdle()

    // Still under the finger, the list has scrolled back while the sheet stays pulled up
    val sheetTop = top(C.Tag.NEARBY_OVERLAY)
    val listScrolledBack = node(C.Tag.NEARBY_LIST).scrolled()
    node(C.Tag.NEARBY_LIST).performTouchInput { up() }
    assertDpEquals("sheet", PULLED_UP_TOP, sheetTop)
    assertTrue(
        "the list went from $listScrolled to $listScrolledBack",
        listScrolledBack < listScrolled,
    )
  }

  @Test
  fun aFlingDownOnThePulledUpSheetTakesItBackToRestWithoutClosingIt() {
    show()
    val restTop = top(C.Tag.NEARBY_OVERLAY)
    pullUp()

    node(C.Tag.NEARBY_GRABBER).performTouchInput {
      swipeWithVelocity(
          center,
          center + Offset(0f, SHORT_DRAG.toPx()),
          endVelocity = FAST_FLING.toPx(),
      )
    }
    composeTestRule.waitForIdle()

    assertDpEquals("sheet", restTop, top(C.Tag.NEARBY_OVERLAY))
    node(C.Tag.NEARBY_SCRIM).assertDoesNotExist()
    assertEquals(0, closed)
  }

  @Test
  fun aShortSlowDragUpSettlesBackAtRest() {
    show()
    val restTop = top(C.Tag.NEARBY_OVERLAY)

    node(C.Tag.NEARBY_GRABBER).performTouchInput {
      swipe(center, center - Offset(0f, SHORT_DRAG.toPx()), durationMillis = SLOW_DRAG_MS)
    }
    composeTestRule.waitForIdle()

    assertDpEquals("sheet", restTop, top(C.Tag.NEARBY_OVERLAY))
    node(C.Tag.NEARBY_SCRIM).assertDoesNotExist()
  }

  @Test
  fun aShortFastFlingUpPullsTheSheetUp() {
    show()

    node(C.Tag.NEARBY_GRABBER).performTouchInput {
      swipeWithVelocity(
          center,
          center - Offset(0f, SHORT_DRAG.toPx()),
          endVelocity = FAST_FLING.toPx(),
      )
    }
    composeTestRule.waitForIdle()

    assertDpEquals("sheet", PULLED_UP_TOP, top(C.Tag.NEARBY_OVERLAY))
  }

  @Test
  fun tappingTheDimmedMapTakesTheSheetBackToRest() {
    show()
    val restTop = top(C.Tag.NEARBY_OVERLAY)
    pullUp()

    node(C.Tag.NEARBY_SCRIM).performTouchInput { click(Offset(centerX, PULLED_UP_TOP.toPx() / 2)) }
    composeTestRule.waitForIdle()

    assertDpEquals("sheet", restTop, top(C.Tag.NEARBY_OVERLAY))
    node(C.Tag.NEARBY_SCRIM).assertDoesNotExist()
  }

  @Test
  fun thePulledUpSheetStaysPulledUpOverRecreation() {
    val restoration = StateRestorationTester(composeTestRule)
    show(restoration)
    pullUp()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.waitForIdle()

    assertDpEquals("sheet", PULLED_UP_TOP, top(C.Tag.NEARBY_OVERLAY))
    node(C.Tag.NEARBY_SCRIM).assertIsDisplayed()
  }

  // #906: on a phone in landscape a quest card is taller than the room under the map's controls
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE_MAP)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onAPhoneInLandscapeThePulledUpSheetCoversTheMapAndShowsAWholeCardWithAcceptQuest() {
    acceptState = NearbyAcceptUiState(available = true)
    show()
    // At rest it stays under the map's controls
    assertDpEquals("top at rest", PULLED_UP_TOP, top(C.Tag.NEARBY_OVERLAY))

    pullUp()
    // The header scrolls away with the cards, leaving them its room
    node(C.Tag.NEARBY_LIST).performScrollToIndex(1)

    val area = node(AREA).getBoundsInRoot()
    val sheet = node(C.Tag.NEARBY_OVERLAY).getBoundsInRoot()
    assertDpEquals("top", area.top, sheet.top)
    assertDpEquals("bottom", area.bottom, sheet.bottom)
    val list = node(C.Tag.NEARBY_LIST).getBoundsInRoot()
    val card = node("${C.Tag.NEARBY_QUEST}_q1").getBoundsInRoot()
    assertTrue("card $card, list $list", card.top >= list.top && card.bottom <= list.bottom)
    composeTestRule.inQuest("q1", C.Tag.NEARBY_ACCEPT).assertIsDisplayed()
  }

  // #906: pulled up in portrait, then turned to landscape
  @Test
  fun aSheetPulledUpInATallAreaCoversItOnceItTurnsShort() {
    show()
    pullUp()

    areaHeight = SHORT_AREA
    composeTestRule.waitForIdle()

    val area = node(AREA).getBoundsInRoot()
    val sheet = node(C.Tag.NEARBY_OVERLAY).getBoundsInRoot()
    assertDpEquals("top", area.top, sheet.top)
    assertDpEquals("bottom", area.bottom, sheet.bottom)
  }

  // #1038: two banners in a short area leave less room under them than the grabber and header need
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun inAShortAreaUnderTwoBannersTheSheetAtRestShowsItsGrabberAndHeaderAndPullsUp() {
    assertShortSheetUnderTwoBannersShowsItsHeaderAndPullsUp()
  }

  // The header's lines grow with the font, less than linearly since Android 14
  @Test
  @Config(fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun withTheLargestFontTheSheetAtRestUnderTwoBannersStillShowsItsWholeHeader() {
    assertShortSheetUnderTwoBannersShowsItsHeaderAndPullsUp()
  }

  private fun assertShortSheetUnderTwoBannersShowsItsHeaderAndPullsUp() {
    areaHeight = SHORT_AREA
    pulledUpTop = TWO_BANNERS_STOP
    show()

    node(C.Tag.NEARBY_GRABBER).assertIsDisplayed()
    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.map_nearby_close))
        .assertIsDisplayed()
    // The header's last line is in the list's view, not cut off under it
    val counter = node(C.Tag.NEARBY_COUNTER).getBoundsInRoot()
    val list = node(C.Tag.NEARBY_LIST).getBoundsInRoot()
    assertTrue("counter $counter, list $list", counter.bottom <= list.bottom)

    pullUp()

    assertDpEquals("top", top(AREA), top(C.Tag.NEARBY_OVERLAY))
  }

  @Test
  // The pill is as wide as its label, which needs a second line only on a very narrow screen
  @Config(qualifiers = VERY_NARROW_PHONE, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onAVeryNarrowScreenWithALargeFontTheNearbyQuestsButtonFitsAndCentresItsWrappedLabel() {
    composeTestRule.setContent { NearbyButton(onClick = {}) }

    // The pill's Figma height
    composeTestRule.assertButtonFitsAndCentresItsLabel(
        C.Tag.NEARBY_BUTTON,
        context.getString(R.string.map_nearby_title),
        minHeight = NEARBY_BUTTON_HEIGHT,
    )
  }

  private companion object {
    const val AREA = "area"
    const val QUEST_COUNT = 10
    /** A drag far longer than the sheet can grow on the test screen. */
    val LONG_DRAG = 600.dp
    /** A drag well under halfway to pulled up. */
    val SHORT_DRAG = 40.dp
    const val SLOW_DRAG_MS = 1_000L
    const val STEPS = 10
    /** Faster than the overlay's fling threshold. */
    val FAST_FLING = 1_800.dp
    /** A stop under two of the map's banners, lower than Figma's [PULLED_UP_TOP]. */
    val LOWER_STOP = 170.dp
    /** As tall as a phone's map in landscape, under [SHORT_MAP_HEIGHT]. */
    val SHORT_AREA = 255.dp
  }
}
