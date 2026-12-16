// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.LENA
import com.github.aroundteam2026.aroundapp.ui.map.TestExplorers.TOM
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests what the map's Explorers mode adds over the map: its empty note and the profile sheet. */
@RunWith(AndroidJUnit4::class)
class ExplorersOverlayTest {
  @get:Rule val compose = createComposeRule()

  private val chats = mutableListOf<String>()
  private var dismissals = 0

  private val listOpenings = mutableListOf<Boolean>()
  private val filtersGiven = mutableListOf<ExplorerFilters>()
  private val picked = mutableListOf<String>()

  private fun show(
      state: NearbyExplorersUiState,
      selectedUid: String? = null,
      listOpen: Boolean = false,
      pulledUpTop: Dp = PULLED_UP_TOP,
  ) {
    compose.setContent {
      AroundAppTheme {
        BoxWithConstraints {
          ExplorersOverlay(
              state,
              selectedUid,
              onStartChat = { chats += it },
              onDismiss = { dismissals++ },
              listOpen = listOpen,
              onListOpenChange = { listOpenings += it },
              onFiltersChange = { filtersGiven += it },
              onPick = { picked += it.uid },
              pulledUpTop = pulledUpTop,
              // As the map works it out
              short = maxHeight < SHORT_MAP_HEIGHT,
          )
        }
      }
    }
  }

  private fun loaded(vararg explorers: NearbyExplorer, offline: Boolean = false) =
      NearbyExplorersUiState(ExplorersStatus.LOADED, explorers.toList(), offline)

  private fun emptyNote() = compose.onNodeWithTag(C.Tag.EXPLORERS_EMPTY)

  @Test
  fun withNoExplorerAroundTheMapSaysSo() {
    show(loaded())

    emptyNote().assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_none_nearby)).assertIsDisplayed()
  }

  @Test
  fun withExplorersAroundItDoesNotSayThereAreNone() {
    show(loaded(LENA))

    emptyNote().assertDoesNotExist()
  }

  @Test
  fun whileTheExplorersAreNotKnownItDoesNotSayThereAreNone() {
    var state by mutableStateOf(NearbyExplorersUiState())
    compose.setContent {
      AroundAppTheme { ExplorersOverlay(state, null, onStartChat = {}, onDismiss = {}) }
    }

    for (status in ExplorersStatus.entries - ExplorersStatus.LOADED) {
      state = NearbyExplorersUiState(status)
      compose.waitForIdle()

      emptyNote().assertDoesNotExist()
    }
  }

  @Test
  fun theNearbyExplorersPillOpensTheList() {
    show(loaded(LENA))

    compose.onNodeWithTag(C.Tag.EXPLORERS_BUTTON).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorers_pill)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORERS_BUTTON).performClick()

    assertEquals(listOf(true), listOpenings)
  }

  @Test
  fun theNoteAndThePillShowTogetherWithNoExplorerAround() {
    show(loaded())

    emptyNote().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORERS_BUTTON).assertIsDisplayed()
  }

  @Test
  fun anOpenListReplacesThePillAndTheNote() {
    show(loaded(), listOpen = true)

    compose.onNodeWithTag(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORERS_BUTTON).assertDoesNotExist()
    emptyNote().assertDoesNotExist()
  }

  @Test
  fun theOpenListHasACardForEachExplorerNearestFirst() {
    show(loaded(LENA, TOM), listOpen = true)

    compose.onAllNodesWithTag(C.Tag.EXPLORER_CARD).assertCountEquals(2)
    compose.onNodeWithTag(C.Tag.NEARBY_COUNTER).assertTextEquals("2 explorers · nearest first")
  }

  @Test
  fun withFiltersLeavingNobodyTheMapSaysNoneMatch() {
    show(loaded().copy(filters = ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_3_H)))

    compose.onNodeWithText(string(R.string.explorers_none_match)).assertIsDisplayed()
  }

  @Test
  fun tappingACardGivesItsExplorer() {
    show(loaded(LENA, TOM), listOpen = true)

    compose.onAllNodesWithTag(C.Tag.EXPLORER_CARD)[1].performClick()

    assertEquals(listOf("tom"), picked)
  }

  @Test
  fun theListsCloseButtonClosesIt() {
    show(loaded(LENA), listOpen = true)

    compose.onNodeWithContentDescription(string(R.string.explorers_close)).performClick()

    assertEquals(listOf(false), listOpenings)
  }

  @Test
  fun aFilterPickedInTheListIsGivenBack() {
    show(loaded(LENA), listOpen = true)
    compose.onNodeWithContentDescription(string(R.string.explorers_filters)).performClick()

    compose.onNodeWithText(string(R.string.explorers_filter_1_h)).performClick()

    assertEquals(listOf(ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_1_H)), filtersGiven)
  }

  @Test
  fun noExplorerIsPickedByDefault() {
    show(loaded(LENA))

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  @Test
  fun aPickedExplorerOpensTheirProfileSheet() {
    show(loaded(LENA, TOM), selectedUid = "tom")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()
    compose.onNodeWithText("Tom K.").assertIsDisplayed()
  }

  @Test
  fun anExplorerWhoLeftHasNoSheet() {
    show(loaded(LENA), selectedUid = "tom")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  // #912: the pick is forgotten once the picked explorer leaves a loaded list
  @Test
  fun aPickedExplorerWhoLeavesTheListIsDismissed() {
    var state by mutableStateOf(loaded(LENA, TOM))
    compose.setContent {
      AroundAppTheme {
        ExplorersOverlay(state, "tom", onStartChat = {}, onDismiss = { dismissals++ })
      }
    }
    compose.waitForIdle()
    assertEquals(0, dismissals)

    state = loaded(LENA)
    compose.waitForIdle()

    assertEquals(1, dismissals)
  }

  // A reload or a lost position doesn't mean the explorer left
  @Test
  fun aPickedExplorerIsKeptWhileTheListIsNotLoaded() {
    var state by mutableStateOf(loaded(LENA, TOM))
    compose.setContent {
      AroundAppTheme {
        ExplorersOverlay(state, "tom", onStartChat = {}, onDismiss = { dismissals++ })
      }
    }

    for (status in ExplorersStatus.entries - ExplorersStatus.LOADED) {
      state = NearbyExplorersUiState(status)
      compose.waitForIdle()
    }

    assertEquals(0, dismissals)
  }

  // #912's steps, with the map's pick: the sheet doesn't open on its own when they show up again
  @Test
  fun anExplorerWhoLeftAndCameBackDoesNotReopenTheirSheet() {
    var state by mutableStateOf(loaded(LENA, TOM))
    var selected by mutableStateOf<String?>("tom")
    compose.setContent {
      AroundAppTheme {
        ExplorersOverlay(state, selected, onStartChat = {}, onDismiss = { selected = null })
      }
    }
    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()

    state = loaded(LENA)
    compose.waitForIdle()
    state = loaded(LENA, TOM)
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  @Test
  fun startChatGivesTheExplorersUid() {
    show(loaded(LENA, TOM), selectedUid = "tom")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT).performClick()

    assertEquals(listOf("tom"), chats)
  }

  @Test
  fun aFailedStartIsShownOnTheSheetOfTheExplorerItFailedFor() {
    show(
        loaded(LENA, TOM).copy(startChatFailedFor = "tom"),
        selectedUid = "tom",
    )

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_FAILED).assertIsDisplayed()
  }

  @Test
  fun aFailedStartForSomeoneElseIsNotShownOnThisSheet() {
    show(
        loaded(LENA, TOM).copy(startChatFailedFor = "lena"),
        selectedUid = "tom",
    )

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_FAILED).assertDoesNotExist()
  }

  @Test
  fun whileAChatIsBeingStartedStartChatIsOff() {
    show(loaded(LENA).copy(startingChat = true), selectedUid = "lena")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT).assertIsNotEnabled()
  }

  @Test
  fun offlineStartChatIsOff() {
    show(loaded(LENA, offline = true), selectedUid = "lena")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT).assertIsNotEnabled()
  }

  @Test
  fun closingTheSheetDismissesIt() {
    show(loaded(LENA), selectedUid = "lena")

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_CLOSE).performClick()
    compose.waitForIdle()

    assertEquals(1, dismissals)
  }

  // The list sits in the quests' own sheet: inset from the edges at rest, the full width and
  // height under its stop once pulled up, with the map dimmed behind it
  @Test
  fun pullingTheListUpMakesItFillTheScreensSides() {
    show(loaded(*Array(12) { LENA.copy(uid = "e$it", name = "Explorer $it") }), listOpen = true)
    val screen = compose.onRoot().getBoundsInRoot()
    val atRest = compose.onNodeWithTag(C.Tag.NEARBY_OVERLAY).getBoundsInRoot()
    assertEquals(16f, atRest.left.value, 0.5f)
    assertEquals(16f, screen.right.value - atRest.right.value, 0.5f)
    compose.onNodeWithTag(C.Tag.NEARBY_SCRIM).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.NEARBY_GRABBER).performTouchInput {
      swipe(center, center - Offset(0f, 600.dp.toPx()), durationMillis = 1_000L)
    }
    compose.waitForIdle()

    val pulledUp = compose.onNodeWithTag(C.Tag.NEARBY_OVERLAY).getBoundsInRoot()
    assertEquals(0f, pulledUp.left.value, 0.5f)
    assertEquals(screen.right.value, pulledUp.right.value, 0.5f)
    assertEquals(screen.bottom.value, pulledUp.bottom.value, 0.5f)
    compose.onNodeWithTag(C.Tag.NEARBY_SCRIM).assertIsDisplayed()
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  // #906: on a phone in landscape the sheet had no room to be pulled up, leaving a strip of a card
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE_MAP)
  fun onAPhoneInLandscapeThePulledUpListShowsAWholeCard() {
    show(loaded(LENA, TOM), listOpen = true)

    pullUp()

    assertFirstCardWhole()
  }

  // #1038: under two banners, the sheet at rest had a sliver, or nothing, to drag
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE_MAP)
  fun onAPhoneInLandscapeUnderTwoBannersTheSheetAtRestShowsItsHeaderAndPullsUp() {
    assertSheetUnderTwoBannersShowsItsHeaderAndPullsUp()
  }

  // The header grows with the font; the sheet measures it rather than guess
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE_MAP, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun withTheLargestFontTheSheetAtRestUnderTwoBannersStillShowsItsHeader() {
    assertSheetUnderTwoBannersShowsItsHeaderAndPullsUp()
  }

  private fun assertSheetUnderTwoBannersShowsItsHeaderAndPullsUp() {
    show(loaded(LENA, TOM), listOpen = true, pulledUpTop = TWO_BANNERS_STOP)

    grabber().assertIsDisplayed()
    compose.onNodeWithContentDescription(string(R.string.explorers_close)).assertIsDisplayed()

    pullUp()

    assertFirstCardWhole()
  }

  private fun grabber() = compose.onNodeWithTag(C.Tag.NEARBY_GRABBER, useUnmergedTree = true)

  /** Drags the sheet's grabber up slowly, well past where it stops, and lets go. */
  private fun pullUp() {
    grabber().performTouchInput {
      swipe(center, center - Offset(0f, 600.dp.toPx()), durationMillis = 1_000L)
    }
    compose.waitForIdle()
  }

  private fun assertFirstCardWhole() {
    val list = compose.onNodeWithTag(C.Tag.EXPLORERS_LIST).getBoundsInRoot()
    val card = compose.onAllNodesWithTag(C.Tag.EXPLORER_CARD)[0].getBoundsInRoot()
    assertTrue("card $card, list $list", card.top >= list.top && card.bottom <= list.bottom)
  }
}
