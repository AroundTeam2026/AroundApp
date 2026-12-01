// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.fakeRefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testUsers
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class VenuePageScreenTest {
  @get:Rule val compose = createComposeRule()

  private var backCalls = 0
  private val tapped = mutableListOf<String>()
  private var retries = 0
  private val detailsOpened = mutableListOf<String>()
  private var detailsClosed = 0
  private var cancels = 0

  private fun show(
      state: VenuePageUiState,
      questRow: VenuePageQuestRow = DefaultQuestRow,
      bottomBar: @Composable (VenuePageQuest?) -> Unit = {},
      showOfflineBanner: Boolean = false,
  ) {
    compose.setContent {
      AroundAppTheme {
        VenuePageContent(
            state,
            onBack = { backCalls++ },
            onQuestTapped = { tapped += it },
            onRetry = { retries++ },
            onQuestDetails = { detailsOpened += it },
            onQuestDetailsClosed = { detailsClosed++ },
            onCancel = { cancels++ },
            questRow = questRow,
            bottomBar = bottomBar,
            showOfflineBanner = showOfflineBanner,
        )
      }
    }
  }

  @Test
  fun offlineThePageShowsTheBannerItself() {
    show(VenuePageUiState(), showOfflineBanner = true)

    compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).assertIsDisplayed()
  }

  @Test
  fun loadingShowsOnlyTheSpinner() {
    show(VenuePageUiState())

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_LOADING).assertIsDisplayed()
    listOf(C.Tag.VENUE_PAGE_HEADER, C.Tag.VENUE_PAGE_NOT_FOUND, C.Tag.VENUE_PAGE_FAILED).forEach {
      compose.onNodeWithTag(it).assertDoesNotExist()
    }
  }

  @Test
  fun aQuestTheVenueNoLongerListsSaysSo() {
    compose.setContent {
      AroundAppTheme {
        VenuePageOnFakes(
            "venue-1",
            onBack = {},
            onSubmitProof = { _, _ -> },
            arrivalQuestId = "gone",
        )
      }
    }

    compose.onNodeWithText("This quest is no longer available.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
  }

  @Test
  fun notFoundSaysSo() {
    show(VenuePageUiState(status = VenuePageStatus.NOT_FOUND))

    compose
        .onNodeWithTag(C.Tag.VENUE_PAGE_NOT_FOUND)
        .assertTextEquals("This venue isn't on Around anymore.")
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_HEADER).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_RETRY).assertDoesNotExist()
  }

  @Test
  fun failedOffersARetry() {
    show(VenuePageUiState(status = VenuePageStatus.FAILED))

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_FAILED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_HEADER).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_RETRY).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun showsTheVenuesHeader() {
    show(LOADED)

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_AVATAR).assertIsDisplayed()
    compose.onNodeWithText("CL").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_NAME).assertTextEquals("Café Lumen")
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_ADDRESS).assertTextEquals("Rue du Pont 1")
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_LOADING).assertDoesNotExist()
  }

  @Test
  fun aVenueWithoutAnAddressShowsNone() {
    show(LOADED.copy(address = null))

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_NAME).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_ADDRESS).assertDoesNotExist()
  }

  @Test
  fun noQuestsShowsTheEmptyState() {
    show(LOADED.copy(quests = emptyList()))

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_HEADER).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.VENUE_PAGE_EMPTY)
        .assertTextEquals("No quests here right now. Check back soon.")
  }

  @Test
  fun theQuestsCardCountsTheQuests() {
    show(LOADED)

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_QUESTS_CARD).assertIsDisplayed()
    compose.onNodeWithText("Quests").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_QUEST_COUNT).assertTextEquals("2 active")
  }

  @Test
  fun noQuestsShowsNoQuestsCard() {
    show(LOADED.copy(quests = emptyList()))

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_QUESTS_CARD).assertDoesNotExist()
  }

  @Test
  fun theQuestRowSlotDrawsEachQuestInOrderWithItsPick() {
    val drawn = mutableListOf<Pair<String, Boolean>>()
    show(
        LOADED.copy(selectedQuestId = "b"),
        questRow = { quest, selected, onClick, _ ->
          drawn += quest.questId to selected
          Text(quest.title, Modifier.testTag("row_${quest.questId}").clickable(onClick = onClick))
        },
    )

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_EMPTY).assertDoesNotExist()
    compose.onNodeWithTag("row_a").assertTextEquals("Quest a")
    compose.onNodeWithTag("row_b").assertTextEquals("Quest b")
    assertEquals(listOf("a" to false, "b" to true), drawn.distinct())

    compose.onNodeWithTag("row_a").performClick()
    assertEquals(listOf("a"), tapped)
  }

  @Test
  fun theDefaultRowsAreQuestRowsThatPickOnTap() {
    show(LOADED.copy(selectedQuestId = "b"))

    compose.onAllNodesWithTag(C.Tag.VENUE_QUEST_ROW).assertCountEquals(2)
    compose.onNodeWithText("Quest b").assertIsSelected()
    compose.onNodeWithText("Quest a").assertIsNotSelected().performClick()

    assertEquals(listOf("a"), tapped)
  }

  @Test
  fun theQuestRowsAreOneChoice() {
    show(LOADED)

    compose
        .onAllNodesWithTag(C.Tag.VENUE_QUEST_ROW)[0]
        .onParent()
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
  }

  @Test
  fun theBottomBarSitsUnderTheListWithThePickedQuest() {
    val given = mutableListOf<VenuePageQuest?>()
    show(
        LOADED.copy(selectedQuestId = "b"),
        bottomBar = {
          given += it
          Text("bar", Modifier.testTag("bar"))
        },
    )

    val list = compose.onNodeWithTag(C.Tag.VENUE_PAGE_QUESTS).fetchSemanticsNode().boundsInRoot
    val bar = compose.onNodeWithTag("bar").fetchSemanticsNode().boundsInRoot
    assertEquals(list.bottom, bar.top)
    assertEquals("b", given.last()?.questId)
  }

  // As when the explorer taps the last quest's card on the map
  @Test
  fun theListScrollsToTheFocusedQuestThenSaysSo() {
    var state by mutableStateOf(LOADED.copy(quests = listOf("a", "b", "c").map { quest(it) }))
    var focusShown = 0
    compose.setContent {
      AroundAppTheme {
        VenuePageContent(
            state,
            {},
            {},
            {},
            onFocusShown = { focusShown++ },
            questRow = { quest, _, _, _ ->
              Text(quest.title, Modifier.testTag("row_${quest.questId}").height(600.dp))
            },
        )
      }
    }
    compose.onNodeWithTag("row_c").assertIsNotDisplayed()

    state = state.copy(focusQuestId = "c")
    compose.waitForIdle()

    compose.onNodeWithTag("row_c").assertIsDisplayed()
    assertEquals(1, focusShown)
  }

  @Test
  fun theBottomBarIsLeftOutUntilTheVenueLoads() {
    var state by mutableStateOf(VenuePageUiState())
    val shownWhile = mutableSetOf<VenuePageStatus>()
    compose.setContent {
      AroundAppTheme {
        VenuePageContent(state, {}, {}, {}, bottomBar = { shownWhile += state.status })
      }
    }

    listOf(VenuePageStatus.NOT_FOUND, VenuePageStatus.FAILED, VenuePageStatus.LOADING).forEach {
      state = VenuePageUiState(status = it)
      compose.waitForIdle()
    }

    assertEquals(emptySet<VenuePageStatus>(), shownWhile)
  }

  @Test
  fun aRowsChevronAsksForItsDetails() {
    show(LOADED)

    compose.onNodeWithContentDescription("Details of Quest b").performClick()

    assertEquals(listOf("b"), detailsOpened)
    assertEquals(emptyList<String>(), tapped)
  }

  @Test
  fun theDetailQuestTakesThePlaceOfTheList() {
    show(LOADED.copy(detailQuestId = "b"))

    compose
        .onNodeWithTag(C.Tag.QUEST_DETAIL_TITLE, useUnmergedTree = true)
        .assertTextEquals("Quest b")
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  @Test
  fun noDetailQuestShowsTheList() {
    show(LOADED)

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertDoesNotExist()
  }

  @Test
  fun theListIsBackWhereItWasWhenTheDetailsClose() {
    var state by mutableStateOf(LOADED.copy(quests = ('a'..'z').map { quest(it.toString()) }))
    compose.setContent {
      AroundAppTheme { VenuePageContent(state, onBack = {}, onQuestTapped = {}, onRetry = {}) }
    }
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_QUESTS).performScrollToNode(hasText("Quest z"))
    compose.onNodeWithText("Quest z").assertIsDisplayed()

    state = state.copy(detailQuestId = "z")
    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertIsDisplayed()
    state = state.copy(detailQuestId = null)

    compose.onNodeWithText("Quest z").assertIsDisplayed()
  }

  @Test
  fun theBackArrowOfTheDetailsClosesThemOnly() {
    show(LOADED.copy(detailQuestId = "a"))

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()

    assertEquals(1, detailsClosed)
    assertEquals(0, backCalls)
  }

  @Test
  fun cancellingFromTheDetailsReachesThePage() {
    show(
        LOADED.copy(
            detailQuestId = "a",
            selectedQuestId = "a",
            acceptedParties = mapOf("a" to 1),
            reservationIds = mapOf("a" to "r"),
            leavesParties = mapOf("r" to false),
        )
    )

    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION).performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    assertEquals(1, cancels)
  }

  @Test
  fun theScreenOpensAndClosesTheDetailsThroughItsViewModel() {
    showScreen(activeQuestsByVenue = { flowOf(listOf(testQuest(id = "a", venueId = VENUE_ID))) })

    compose.onNodeWithContentDescription("Details of Order the secret menu").performClick()
    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
  }

  @Test
  fun theBackArrowCallsBack() {
    show(LOADED)

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()

    assertEquals(1, backCalls)
  }

  @Test
  fun theScreenPicksAndUnpicksThroughItsViewModel() {
    showScreen(activeQuestsByVenue = { flowOf(listOf(testQuest(id = "a", venueId = VENUE_ID))) })

    compose.onNodeWithText("Order the secret menu").performClick().assertIsSelected()
    compose.onNodeWithText("Order the secret menu").performClick().assertIsNotSelected()
  }

  @Test
  fun withoutABottomBarThePageShowsTheAcceptBarForThePickedQuest() {
    var accepts = 0
    compose.setContent {
      AroundAppTheme {
        VenuePageContent(
            LOADED.copy(selectedQuestId = "a"),
            onBack = {},
            onQuestTapped = {},
            onRetry = {},
            onAccept = { accepts++ },
        )
      }
    }

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).performClick()

    assertEquals(1, accepts)
  }

  @Test
  fun acceptingThePickedQuestBooksItThroughTheViewModel() {
    val party = FakePartyRepository()
    val reservations = FakeReservationRepository(party = party)
    showScreen(
        activeQuestsByVenue = { flowOf(listOf(testQuest(id = "a", venueId = VENUE_ID))) },
        party = party,
        reservations = reservations,
    )
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BAR).assertDoesNotExist()

    compose.onNodeWithText("Order the secret menu").performClick()
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).performClick()

    val booked = runBlocking { reservations.observeForExplorer("explorer").first() }
    assertEquals(listOf("a"), booked.map { it.questId })
    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun theScreenRetriesThroughItsViewModel() {
    var calls = 0
    showScreen(
        activeQuestsByVenue = {
          if (calls++ == 0) failing() else flowOf(listOf(testQuest(id = "a", venueId = VENUE_ID)))
        }
    )

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_RETRY).performClick()

    compose.onNodeWithTag(C.Tag.VENUE_PAGE_NAME).assertTextEquals("Café Lumen")
    compose.onNodeWithText("Order the secret menu").assertIsDisplayed()
  }

  // The proof form needs the venue's name, which only the page knows
  @Test
  fun submittingTheProofOfAnApprovedQuestPassesItsReservationAndTheVenue() {
    val party = FakePartyRepository()
    val reservations = FakeReservationRepository(party = party)
    val id = runBlocking {
      val id =
          reservations
              .createReservation(newPendingReservation("a", VENUE_ID, "Ece", 0L), "explorer")
              .getOrThrow()
      reservations.updateStatus(id, ReservationStatus.APPROVED).getOrThrow()
      id
    }
    val opened = mutableListOf<Pair<String, String>>()
    showScreen(
        activeQuestsByVenue = { flowOf(listOf(testQuest(id = "a", venueId = VENUE_ID))) },
        party = party,
        reservations = reservations,
        onSubmitProof = { reservation, venue -> opened += reservation to venue },
    )

    compose.onNodeWithContentDescription("Details of Order the secret menu").performClick()
    compose.onNodeWithTag(C.Tag.SUBMIT_PROOF_BUTTON).performClick()

    assertEquals(listOf(id to "Café Lumen"), opened)
  }

  private fun showScreen(
      activeQuestsByVenue: (String) -> Flow<List<Quest>>,
      party: FakePartyRepository = FakePartyRepository(),
      reservations: FakeReservationRepository = FakeReservationRepository(party = party),
      onSubmitProof: (String, String) -> Unit = { _, _ -> },
  ) {
    val viewModel =
        VenuePageViewModel(
            VENUE_ID,
            FakeVenueRepository(listOf(testVenue(id = VENUE_ID, name = "Café Lumen"))),
            ScriptedQuestRepository(activeQuestsByVenue = activeQuestsByVenue),
            reservations,
            testUsers("explorer"),
            party,
            FakeCompletionRepository(),
            FakeConnectivityRepository(),
            FakeProofUploadQueue(),
            "explorer",
            refusedWrites = fakeRefusedWrites(),
        )
    compose.setContent {
      AroundAppTheme { VenuePageScreen(viewModel, onBack = {}, onSubmitProof = onSubmitProof) }
    }
  }

  private fun <T> failing(): Flow<T> = flow { throw IOException("offline") }

  private companion object {

    fun quest(id: String) =
        VenuePageQuest(
            questId = id,
            title = "Quest $id",
            description = "",
            requirements = "",
            proofType = ProofType.PHOTO,
            minPartySize = 1,
            reward = null,
        )

    val LOADED =
        VenuePageUiState(
            status = VenuePageStatus.LOADED,
            venueName = "Café Lumen",
            avatar = VenueAvatar.Initials("CL"),
            address = "Rue du Pont 1",
            quests = listOf(quest("a"), quest("b")),
        )
  }
}
