// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_SIZE
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.fakeRefusedWrites
import com.github.aroundteam2026.aroundapp.model.rewardExpiringAt
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testUsers
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VenuePageViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  /** The test's clock: [START] plus the virtual time the test has advanced. */
  private val clock = { START + dispatcher.scheduler.currentTime }

  private val venue = testVenue(id = VENUE_ID, name = "Café Lumen", address = "Rue du Pont 1")
  private val venues = FakeVenueRepository(listOf(venue))
  private val quests = MutableStateFlow(listOf(testQuest(id = "a", venueId = VENUE_ID)))
  private var questRepository = ScriptedQuestRepository(activeQuestsByVenue = { quests })
  private var venueRepository: VenueRepository = venues

  private val party = FakePartyRepository()

  /** The quest whose details the page opens as it arrives, as the route asks; none if null. */
  private var arrival: String? = null

  /** The quest the page scrolls to and picks as it arrives, as the route asks; none if null. */
  private var focus: String? = null

  private val viewModel by lazy {
    VenuePageViewModel(
        VENUE_ID,
        venueRepository,
        questRepository,
        FakeReservationRepository(party = party),
        testUsers("explorer"),
        party,
        FakeCompletionRepository(),
        FakeConnectivityRepository(),
        FakeProofUploadQueue(),
        "explorer",
        clock,
        arrival,
        focus,
        refusedWrites = fakeRefusedWrites(),
    )
  }

  private val state
    get() = viewModel.uiState.value

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  private fun ids() = state.quests.map { it.questId }

  @Test fun startsLoading() = test { assertEquals(VenuePageUiState(), state) }

  @Test
  fun showsTheVenueAndItsQuests() = test {
    viewModel
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, state.status)
    assertEquals("Café Lumen", state.venueName)
    assertEquals(VenueAvatar.Initials("CL"), state.avatar)
    assertEquals("Rue du Pont 1", state.address)
    assertEquals(listOf("a"), ids())
    // Opened without a quest, the page picks none
    assertNull(state.selectedQuestId)
    assertNull(state.focusQuestId)
  }

  // As when the explorer taps the quest's card on the map
  @Test
  fun picksAndFocusesTheQuestItFocusesOnOnceLoadedWithoutOpeningIt() = test {
    focus = "a"
    viewModel
    runCurrent()

    assertEquals("a", state.selectedQuestId)
    assertEquals("a", state.focusQuestId)
    assertNull(state.detailQuestId)

    viewModel.onFocusShown()
    assertNull(state.focusQuestId)
    assertEquals("a", state.selectedQuestId)
  }

  // Otherwise the page would keep a focus with no row to scroll to, and jump if the quest came back
  @Test
  fun aFocusedQuestThatLeavesTheListIsNoLongerFocused() = test {
    quests.value =
        listOf(
            testQuest(id = "a", venueId = VENUE_ID, reward = rewardExpiringAt(START + 60_000)),
            testQuest(id = "b", venueId = VENUE_ID),
        )
    focus = "a"
    viewModel
    runCurrent()
    assertEquals("a", state.focusQuestId)

    advanceTimeBy(60_000)
    runCurrent()
    assertNull(state.focusQuestId)

    quests.value =
        quests.value.map { if (it.id == "a") testQuest(id = "a", venueId = VENUE_ID) else it }
    runCurrent()
    assertNull(state.focusQuestId)
  }

  @Test
  fun focusingOnAQuestItDoesNotListPicksNothing() = test {
    focus = "gone"
    viewModel
    runCurrent()
    quests.value = quests.value + testQuest(id = "gone", venueId = VENUE_ID)
    runCurrent()

    assertNull(state.selectedQuestId)
    assertNull(state.focusQuestId)
  }

  // As when the explorer taps the quest's card on the Quests tab
  @Test
  fun opensTheDetailsOfTheQuestItArrivesAtOnceLoaded() = test {
    arrival = "a"
    viewModel
    runCurrent()

    assertEquals("a", state.detailQuestId)
    assertTrue(state.detailsLeaveThePage)
  }

  @Test
  fun arrivingAtAQuestItDoesNotListShowsTheListAndSaysSoOnce() = test {
    arrival = "gone"
    viewModel
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, state.status)
    assertNull(state.detailQuestId)
    assertTrue(state.arrivalMissed)

    viewModel.onArrivalMissedShown()
    quests.value = quests.value + testQuest(id = "b", venueId = VENUE_ID)
    runCurrent()

    assertFalse(state.arrivalMissed)
  }

  // Coming back, e.g. when its venue extends an expired reward, doesn't open it again
  @Test
  fun opensTheDetailsItArrivesAtOnlyOnce() = test {
    arrival = "a"
    viewModel
    runCurrent()
    quests.value = emptyList()
    runCurrent()
    quests.value = listOf(testQuest(id = "a", venueId = VENUE_ID))
    runCurrent()

    assertNull(state.detailQuestId)
  }

  @Test
  fun withoutAQuestToArriveAtNoDetailsOpen() = test {
    viewModel
    runCurrent()

    assertNull(state.detailQuestId)
  }

  @Test
  fun asksForTheQuestsOfItsOwnVenue() = test {
    val asked = mutableListOf<String>()
    questRepository =
        ScriptedQuestRepository(
            activeQuestsByVenue = {
              asked += it
              quests
            }
        )
    viewModel
    runCurrent()

    assertEquals(listOf(VENUE_ID), asked)
  }

  @Test
  fun readsOnlyTheVenuesActiveQuests() = test {
    questRepository =
        ScriptedQuestRepository(
            questsByVenue = { throw AssertionError("The page read the venue's drafts too") },
            activeQuestsByVenue = { quests },
        )
    viewModel
    runCurrent()

    assertEquals(listOf("a"), ids())
  }

  @Test
  fun aVenueWithoutValidQuestsIsLoadedWithAnEmptyList() = test {
    quests.value = emptyList()
    viewModel
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, state.status)
    assertTrue(state.quests.isEmpty())
  }

  @Test
  fun anUnknownVenueIsNotFound() = test {
    venueRepository = FakeVenueRepository()
    viewModel
    runCurrent()

    assertEquals(VenuePageUiState(status = VenuePageStatus.NOT_FOUND), state)
  }

  @Test
  fun followsChangesToTheVenue() = test {
    val shown = MutableStateFlow<Venue?>(venue)
    venueRepository = ScriptedVenueRepository(shown)
    viewModel
    runCurrent()

    shown.value = venue.copy(name = "Bar Nocturne", address = null)
    runCurrent()

    assertEquals("Bar Nocturne", state.venueName)
    assertEquals(VenueAvatar.Initials("BN"), state.avatar)
    assertNull(state.address)
  }

  @Test
  fun aVenueCreatedLaterIsShown() = test {
    val shown = MutableStateFlow<Venue?>(null)
    venueRepository = ScriptedVenueRepository(shown)
    viewModel
    runCurrent()
    assertEquals(VenuePageStatus.NOT_FOUND, state.status)

    shown.value = venue
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, state.status)
    assertEquals(listOf("a"), ids())
  }

  @Test
  fun aVenueThatDisappearsIsNotFound() = test {
    val shown = MutableStateFlow<Venue?>(venue)
    venueRepository = ScriptedVenueRepository(shown)
    viewModel
    runCurrent()

    shown.value = null
    runCurrent()

    // Nothing of the venue that was shown is left
    assertEquals(VenuePageUiState(status = VenuePageStatus.NOT_FOUND), state)
  }

  @Test
  fun followsChangesToTheQuests() = test {
    viewModel
    runCurrent()

    quests.value = quests.value + testQuest(id = "b", venueId = VENUE_ID, createdAt = 2_000)
    runCurrent()

    assertEquals(listOf("b", "a"), ids())
  }

  @Test
  fun theFeaturedQuestComesFirst() = test {
    venueRepository = FakeVenueRepository(listOf(venue.copy(featuredQuestId = "a")))
    quests.value = quests.value + testQuest(id = "b", venueId = VENUE_ID, createdAt = 2_000)
    viewModel
    runCurrent()

    assertEquals(listOf("a", "b"), ids())
  }

  @Test
  fun aQuestLeavesThePageWhenItsRewardExpires() = test {
    quests.value =
        listOf(
            testQuest(id = "a", venueId = VENUE_ID),
            testQuest(id = "b", venueId = VENUE_ID, reward = rewardExpiringAt(START + 60_000)),
        )
    viewModel
    runCurrent()
    assertEquals(listOf("a", "b"), ids())

    advanceTimeBy(59_999)
    runCurrent()
    assertEquals(listOf("a", "b"), ids())

    advanceTimeBy(1)
    runCurrent()
    assertEquals(listOf("a"), ids())
  }

  @Test
  fun aPickedQuestIsUnpickedWhenItsRewardExpires() = test {
    quests.value =
        listOf(testQuest(id = "a", venueId = VENUE_ID, reward = rewardExpiringAt(START + 1_000)))
    viewModel
    runCurrent()
    viewModel.onQuestSelected("a")

    advanceTimeBy(1_000)
    runCurrent()

    assertNull(state.selectedQuestId)
  }

  @Test
  fun aPickedQuestStaysPickedWhileTheQuestsChange() = test {
    viewModel
    runCurrent()
    viewModel.onQuestSelected("a")

    quests.value = quests.value + testQuest(id = "b", venueId = VENUE_ID)
    runCurrent()

    assertEquals("a", state.selectedQuestId)
  }

  @Test
  fun showsWhereTheVenueIs() = test {
    val location = Location(46.52, 6.63)
    venueRepository = FakeVenueRepository(listOf(venue.copy(location = location)))
    viewModel
    runCurrent()

    assertEquals(location, state.venueLocation)
  }

  @Test
  fun aQuestCarriesItsOwnLocationOrNone() = test {
    val away = Location(46.5191, 6.5668)
    quests.value =
        listOf(testQuest(id = "a", venueId = VENUE_ID), testQuest("b", VENUE_ID, location = away))
    viewModel
    runCurrent()

    val byId = state.quests.associateBy { it.questId }
    assertEquals(null, byId.getValue("a").location)
    assertEquals(away, byId.getValue("b").location)
  }

  // #1101: the details then say "Exactly 10" and not "Bigger groups welcome"
  @Test
  fun aQuestOfAtLeastTheMaximumIsShownAsExact() = test {
    quests.value =
        listOf(
            testQuest(id = "a", venueId = VENUE_ID, minPartySize = MAX_PARTY_SIZE - 1),
            testQuest(id = "b", venueId = VENUE_ID, minPartySize = MAX_PARTY_SIZE),
        )
    viewModel
    runCurrent()

    val byId = state.quests.associateBy { it.questId }
    assertFalse(byId.getValue("a").exactPartySize)
    assertTrue(byId.getValue("b").exactPartySize)
  }

  @Test
  fun theDetailsOpenAndClose() = test {
    viewModel
    runCurrent()

    viewModel.onQuestDetailsOpened("a")
    assertEquals("a", state.detailQuest?.questId)
    assertEquals("a", state.selectedQuestId)

    viewModel.onQuestDetailsClosed()
    assertNull(state.detailQuestId)
  }

  @Test
  fun theDetailsCloseWhenTheirRewardExpires() = test {
    quests.value =
        listOf(testQuest(id = "a", venueId = VENUE_ID, reward = rewardExpiringAt(START + 1_000)))
    viewModel
    runCurrent()
    viewModel.onQuestDetailsOpened("a")

    advanceTimeBy(1_000)
    runCurrent()

    assertNull(state.detailQuestId)
  }

  @Test
  fun tappingAQuestPicksIt() = test {
    viewModel
    runCurrent()

    viewModel.onQuestSelected("a")
    assertEquals("a", state.selectedQuestId)

    viewModel.onQuestSelected("a")
    assertNull(state.selectedQuestId)
  }

  @Test
  fun failingQuestsFailThePage() = test {
    questRepository = ScriptedQuestRepository(activeQuestsByVenue = { failing() })
    viewModel
    runCurrent()

    assertEquals(VenuePageUiState(status = VenuePageStatus.FAILED), state)
  }

  @Test
  fun aFailingVenueFailsThePage() = test {
    venueRepository = ScriptedVenueRepository(failing())
    viewModel
    runCurrent()

    assertEquals(VenuePageStatus.FAILED, state.status)
  }

  @Test
  fun retryingAfterAFailureListensAgain() = test {
    var fails = true
    questRepository =
        ScriptedQuestRepository(activeQuestsByVenue = { if (fails) failing() else quests })
    viewModel
    runCurrent()
    assertEquals(VenuePageStatus.FAILED, state.status)

    fails = false
    viewModel.onRetry()
    assertEquals(VenuePageStatus.LOADING, state.status)
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, state.status)
    assertEquals(listOf("a"), ids())
  }

  @Test
  fun aLoadedPageThatFailsIsClearedAndRetriesWithNothingPicked() = test {
    // Null stands for the connection dropping while the page is shown
    val live = MutableStateFlow<List<Quest>?>(quests.value)
    questRepository =
        ScriptedQuestRepository(
            activeQuestsByVenue = { live.map { it ?: throw IOException("connection lost") } }
        )
    viewModel
    runCurrent()
    viewModel.onQuestSelected("a")

    live.value = null
    runCurrent()
    assertEquals(VenuePageUiState(status = VenuePageStatus.FAILED), state)

    live.value = quests.value
    viewModel.onRetry()
    runCurrent()
    assertEquals(VenuePageStatus.LOADED, state.status)
    assertEquals(listOf("a"), ids())
    assertNull(state.selectedQuestId)
  }

  @Test
  fun retryingWithoutAFailureDoesNothing() = test {
    var listens = 0
    questRepository =
        ScriptedQuestRepository(
            activeQuestsByVenue = {
              listens++
              quests
            }
        )
    viewModel
    runCurrent()

    viewModel.onRetry()
    runCurrent()

    assertEquals(1, listens)
    assertEquals(VenuePageStatus.LOADED, state.status)
  }

  private fun <T> failing(): Flow<T> = flow { throw IOException("offline") }

  private companion object {

    /** When the tests start, in epoch milliseconds. */
    const val START = 1_800_000_000_000L
  }
}

/** A [VenueRepository] whose venue is whatever [venue] emits. */
private class ScriptedVenueRepository(private val venue: Flow<Venue?>) : VenueRepository {
  override fun observeVenue(venueId: String): Flow<Venue?> = venue

  override suspend fun getVenue(venueId: String): Venue? = null

  override suspend fun createVenue(venue: Venue) = Result.success(Unit)

  override suspend fun setArea(
      venueId: String,
      location: Location,
      radiusMeters: Int,
      address: String?,
  ) = Result.success(Unit)

  override suspend fun setName(venueId: String, name: String) = Result.success(Unit)

  override suspend fun setPicture(venueId: String, pictureUrl: String?) = Result.success(Unit)
}
