// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.AICHA
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.LENA
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.TOM
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Tests the explorers' list in the nearby sheet: its header, its cards and what replaces them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExplorersPagerTest {
  @get:Rule val compose = createComposeRule()

  private val opened = mutableListOf<String>()
  private var closings = 0
  private var retries = 0

  private fun show(
      explorers: List<NearbyExplorer>,
      status: ExplorersStatus = ExplorersStatus.LOADED,
      filters: ExplorerFilters = ExplorerFilters(),
      pictures: Map<String, ImageBitmap> = emptyMap(),
  ) {
    compose.setContent {
      AroundAppTheme {
        ExplorersPager(
            status,
            explorers,
            filters,
            onFiltersChange = {},
            pictures,
            onOpen = { opened += it.uid },
            onClose = { closings++ },
            onRetry = { retries++ },
        )
      }
    }
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  @Test
  fun itListsTheExplorersInTheOrderGiven() {
    show(listOf(LENA, TOM, AICHA))

    val cards = compose.onAllNodesWithTag(C.Tag.EXPLORER_CARD)
    cards[0].assertTextContains("Lena M.")
    cards[1].assertTextContains("Tom K.")
    cards[2].assertTextContains("Aïcha J.")
  }

  @Test
  fun aCardShowsThePictureItIsGivenAndOthersShowInitials() {
    val lenaPicture = "gs://bucket/lena"
    show(
        listOf(LENA.copy(pictureUrl = lenaPicture), TOM),
        pictures = mapOf(lenaPicture to ImageBitmap(8, 8)),
    )

    compose
        .onAllNodesWithTag(C.Tag.EXPLORER_CARD_PICTURE, useUnmergedTree = true)
        .assertCountEquals(1)
    compose.onNodeWithText("LM", useUnmergedTree = true).assertDoesNotExist()
    compose.onNodeWithText("TK", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun theHeaderCountsThemNearestFirst() {
    show(listOf(LENA, TOM))

    compose.onNodeWithText(string(R.string.explorers_nearby_title)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.NEARBY_COUNTER).assertTextEquals("2 explorers · nearest first")
  }

  @Test
  fun oneExplorerIsNotPlural() {
    show(listOf(LENA))

    compose.onNodeWithTag(C.Tag.NEARBY_COUNTER).assertTextEquals("1 explorer · nearest first")
  }

  @Test
  fun tappingACardOpensThatExplorer() {
    show(listOf(LENA, TOM))

    compose.onAllNodesWithTag(C.Tag.EXPLORER_CARD)[1].performClick()

    assertEquals(listOf("tom"), opened)
  }

  @Test
  fun theCloseButtonClosesTheList() {
    show(listOf(LENA))

    compose.onNodeWithContentDescription(string(R.string.explorers_close)).performClick()

    assertEquals(1, closings)
  }

  @Test
  fun withNoExplorerAnEmptyStateReplacesTheList() {
    show(emptyList())

    compose.onNodeWithTag(C.Tag.EXPLORERS_LIST).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_empty_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_empty_body)).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.NEARBY_COUNTER)
        .assertTextEquals(string(R.string.explorers_nobody_visible))
  }

  @Test
  fun aFilterThatLeavesNoneSaysNoneAreWithinReach() {
    show(emptyList(), filters = ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_2_H))

    compose.onNodeWithText(string(R.string.explorers_no_match)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_empty_title)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.NEARBY_COUNTER).assertDoesNotExist()
  }

  @Test
  fun untilTheyAreLoadedALineSaysWhereTheSearchStands() {
    val lines =
        mapOf(
            ExplorersStatus.LOCATING to R.string.explorers_loading,
            ExplorersStatus.LOADING to R.string.explorers_loading,
            ExplorersStatus.NO_LOCATION to R.string.explorers_no_location,
            ExplorersStatus.FAILED to R.string.explorers_failed,
        )
    var status by mutableStateOf(ExplorersStatus.LOCATING)
    compose.setContent {
      AroundAppTheme {
        ExplorersPager(
            status,
            emptyList(),
            ExplorerFilters(),
            onFiltersChange = {},
            emptyMap(),
            onOpen = {},
            onClose = {},
            onRetry = {},
        )
      }
    }

    for ((searchStatus, line) in lines) {
      status = searchStatus
      compose.waitForIdle()

      compose.onNodeWithTag(C.Tag.EXPLORERS_STATUS).assertTextEquals(string(line))
      compose.onNodeWithTag(C.Tag.EXPLORERS_LIST).assertDoesNotExist()
      compose.onNodeWithTag(C.Tag.EXPLORERS_SHEET_EMPTY).assertDoesNotExist()
    }
  }

  /** Shows the pager with no explorer, at the [status] a test can change. */
  private fun showStatus(status: () -> ExplorersStatus) {
    compose.setContent {
      AroundAppTheme {
        ExplorersPager(
            status(),
            emptyList(),
            ExplorerFilters(),
            onFiltersChange = {},
            emptyMap(),
            onOpen = {},
            onClose = {},
            onRetry = { retries++ },
        )
      }
    }
  }

  // Nothing else loads them again while the phone stays online, nor finds a position turned on
  // from the quick settings (#913)
  @Test
  fun aStuckSearchHasATryAgainButtonThatRetries() {
    var status by mutableStateOf(ExplorersStatus.NO_LOCATION)
    showStatus { status }

    for ((stuck, tapped) in listOf(ExplorersStatus.NO_LOCATION to 1, ExplorersStatus.FAILED to 2)) {
      status = stuck
      compose.waitForIdle()

      compose.onNodeWithTag(C.Tag.EXPLORERS_RETRY).assertTextEquals(string(R.string.try_again))
      compose.onNodeWithTag(C.Tag.EXPLORERS_RETRY).performClick()

      assertEquals("$stuck", tapped, retries)
    }
  }

  @Test
  fun aSearchUnderWayHasNoTryAgainButton() {
    var status by mutableStateOf(ExplorersStatus.LOCATING)
    showStatus { status }

    for (underWay in listOf(ExplorersStatus.LOCATING, ExplorersStatus.LOADING)) {
      status = underWay
      compose.waitForIdle()

      compose.onNodeWithTag(C.Tag.EXPLORERS_RETRY).assertDoesNotExist()
    }
  }

  @Test
  fun theFilterButtonOpensTheExplorersFiltersAndHasADotWhileOneIsOn() {
    show(listOf(LENA), filters = ExplorerFilters(walk = WalkFilter.WITHIN_5_MIN))

    compose.onNodeWithContentDescription(string(R.string.explorers_filters)).performClick()

    compose.onNodeWithText(string(R.string.explorers_filter_walk)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_filter_free_for)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.NEARBY_FILTERS_ON, useUnmergedTree = true).assertIsDisplayed()
  }
}
