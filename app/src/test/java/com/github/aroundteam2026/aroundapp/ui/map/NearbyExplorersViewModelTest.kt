// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.GatedDirectChats
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.ExplorerPresence
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel.Companion.NEARBY_RADIUS_METERS
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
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

/** Tests how [NearbyExplorersViewModel] finds the explorers around the user and keeps up. */
@OptIn(ExperimentalCoroutinesApi::class)
class NearbyExplorersViewModelTest {

  private val dispatcher = StandardTestDispatcher()

  /** The user, at the Place de la Palud in Lausanne. */
  private val here = Location(46.5210, 6.6330)
  private val minute = 60_000L

  private val location = FakeLocationRepository(here)
  private val presences = WatchedPresences(FakePresenceRepository(now = { START }))
  private val users = FakeUserRepository()
  private val connectivity = FakeConnectivityRepository()
  private val fakeChats = FakeDirectChatRepository { START + dispatcher.scheduler.currentTime }
  private var chats = GatedDirectChats(fakeChats)

  private val viewModel by lazy {
    NearbyExplorersViewModel(
        explorerUid = "me",
        locationRepository = location,
        presenceRepository = presences,
        userRepository = users,
        connectivityRepository = connectivity,
        chatRepository = chats,
        pictureRepository = FakeUserPictureRepository(),
        clock = { START + dispatcher.scheduler.currentTime + slept },
    )
  }

  /** How far the clock moved while the phone slept, which the waits don't count. */
  private var slept = 0L

  /** Moves the clock [ms] ahead without running the waits, as a phone in deep sleep does. */
  private fun sleepFor(ms: Long) {
    slept += ms
  }

  private val state
    get() = viewModel.uiState.value

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** Shows [uid] [northMeters] north of the user, for [minutes] from the start of the test. */
  private suspend fun visible(uid: String, northMeters: Double, minutes: Long = 60) {
    val there = Location(here.lat + northMeters / 111_195.0, here.lng)
    presences.show(uid, there, availableUntil = START + minutes * minute).getOrThrow()
  }

  private suspend fun explorer(uid: String, name: String = uid) {
    users.createUser(User(uid, name, Role.EXPLORER, createdAt = 0L))
  }

  /** Answers the location permission and lets the view model look the user up. */
  private fun TestScope.located(granted: Boolean = true) {
    viewModel.onLocationPermissionResult(granted)
    runCurrent()
  }

  /** Takes the device offline for long enough that the view model says so. */
  private fun TestScope.goOffline() {
    connectivity.online.value = false
    advanceTimeBy(OFFLINE_HINT_DELAY_MS)
    runCurrent()
  }

  // #736: the map's chat button counts the chat documents, and a chat drops when it closes
  @Test
  fun openChatCount_countsMyOpenChatsAndDropsEachWhenItCloses() = test {
    backgroundScope.launch { viewModel.openChatCount.collect {} }
    runCurrent()
    assertEquals(0, viewModel.openChatCount.value)
    fakeChats.startChat("me", "sam").getOrThrow()
    advanceTimeBy(minute)
    fakeChats.startChat("me", "lena").getOrThrow()
    // Someone else's chat isn't mine to count
    fakeChats.startChat("tom", "ana").getOrThrow()
    runCurrent()
    assertEquals(2, viewModel.openChatCount.value)

    advanceTimeBy(CHAT_DURATION.inWholeMilliseconds - minute)
    runCurrent()
    assertEquals(1, viewModel.openChatCount.value)
    advanceTimeBy(minute)
    runCurrent()
    assertEquals(0, viewModel.openChatCount.value)
  }

  @Test
  fun openChatCount_isZeroWhenTheChatsCantBeRead() = test {
    fakeChats.startChat("me", "sam").getOrThrow()
    val broken =
        NearbyExplorersViewModel(
            "me",
            location,
            presences,
            users,
            connectivity,
            BrokenChats(fakeChats),
            FakeUserPictureRepository(),
            clock = { START + dispatcher.scheduler.currentTime },
        )
    backgroundScope.launch { broken.openChatCount.collect {} }
    runCurrent()

    assertEquals(0, broken.openChatCount.value)
  }

  @Test
  fun isLocatingUntilThePermissionIsAnswered() = test {
    runCurrent()

    assertEquals(NearbyExplorersUiState(ExplorersStatus.LOCATING), state)
  }

  @Test
  fun aRefusedPermissionSaysThereIsNoLocationAndListsNobody() = test {
    located(granted = false)

    assertEquals(NearbyExplorersUiState(ExplorersStatus.NO_LOCATION), state)
    assertEquals(emptyList<GeoBounds>(), presences.asked)
  }

  @Test
  fun noFixSaysThereIsNoLocation() = test {
    location.location = null

    located()

    assertEquals(ExplorersStatus.NO_LOCATION, state.status)
  }

  @Test
  fun isLoadingUntilTheExplorersAnswer() = test {
    presences.gate = CompletableDeferred()

    located()

    assertEquals(NearbyExplorersUiState(ExplorersStatus.LOADING), state)
  }

  @Test
  fun listsTheOtherExplorersAroundTheUserNearestFirst() = test {
    explorer("me")
    explorer("lea", "Lea")
    explorer("noe", "Noé")
    visible("lea", 800.0)
    visible("me", 0.0)
    visible("noe", 200.0)

    located()

    assertEquals(ExplorersStatus.LOADED, state.status)
    assertEquals(listOf("Noé", "Lea"), state.explorers.map { it.name })
    assertEquals(listOf(here.boundsWithin(NEARBY_RADIUS_METERS)), presences.asked)
  }

  @Test
  fun noExplorerAroundIsLoadedAndEmpty() = test {
    located()

    assertEquals(NearbyExplorersUiState(ExplorersStatus.LOADED), state)
  }

  @Test
  fun anExplorerLeavesTheListWhenTheirTimeRunsOut() = test {
    explorer("soon")
    explorer("later")
    visible("soon", 100.0, minutes = 10)
    visible("later", 200.0, minutes = 30)
    located()

    advanceTimeBy(10 * minute - 1)
    runCurrent()
    assertEquals(listOf("soon", "later"), state.explorers.map { it.uid })

    advanceTimeBy(1)
    runCurrent()
    assertEquals(listOf("later"), state.explorers.map { it.uid })

    advanceTimeBy(20 * minute)
    runCurrent()
    assertEquals(NearbyExplorersUiState(ExplorersStatus.LOADED), state)
  }

  @Test
  fun keepsUpWithExplorersShowingThemselvesAndRenaming() = test {
    explorer("lea", "Lea")
    explorer("noe", "Noé")
    visible("lea", 300.0)
    located()

    visible("noe", 100.0)
    users.updateProfile("lea", "Léa", pictureUrl = "pics/lea")
    runCurrent()

    assertEquals(listOf("Noé", "Léa"), state.explorers.map { it.name })
    assertEquals("pics/lea", state.explorers.last().pictureUrl)
  }

  @Test
  fun anExplorerWhoHidesLeavesTheList() = test {
    explorer("lea")
    visible("lea", 300.0)
    located()

    presences.hide("lea").getOrThrow()
    runCurrent()

    assertEquals(NearbyExplorersUiState(ExplorersStatus.LOADED), state)
  }

  @Test
  fun filtersLeaveOutTheExplorersTooFarToWalkUntilReset() = test {
    explorer("lea")
    explorer("noe")
    visible("lea", 300.0) // a 4 min walk
    visible("noe", 900.0) // a 12 min walk
    located()

    viewModel.onFiltersChange(ExplorerFilters(walk = WalkFilter.WITHIN_10_MIN))
    runCurrent()
    assertEquals(listOf("lea"), state.explorers.map { it.uid })

    viewModel.onFiltersChange(ExplorerFilters())
    runCurrent()
    assertEquals(listOf("lea", "noe"), state.explorers.map { it.uid })
  }

  @Test
  fun anExplorerLeavesOnceTheirTimeLeftIsShorterThanTheFilter() = test {
    explorer("lea")
    visible("lea", 100.0, minutes = 90)
    located()
    viewModel.onFiltersChange(ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_1_H))

    advanceTimeBy(30 * minute)
    runCurrent()
    assertEquals(listOf("lea"), state.explorers.map { it.uid })

    advanceTimeBy(1)
    runCurrent()
    assertEquals(emptyList<NearbyExplorer>(), state.explorers)
  }

  @Test
  fun anExplorerWhoseTimeRanOutWhileThePhoneSleptLeavesWhenTheMapResumes() = test {
    explorer("soon")
    explorer("later")
    visible("soon", 100.0, minutes = 10)
    visible("later", 200.0, minutes = 30)
    located()

    sleepFor(15 * minute)
    runCurrent()
    // The wait for "soon" stopped with the phone, so they are still listed until the map resumes
    assertEquals(listOf("soon", "later"), state.explorers.map { it.uid })

    viewModel.onResume()
    runCurrent()
    assertEquals(listOf("later"), state.explorers.map { it.uid })
    assertEquals(1, presences.asked.size)
  }

  @Test
  fun anExplorerWhoseTimeLeftGotShorterThanTheFilterWhileThePhoneSleptLeavesWhenTheMapResumes() =
      test {
        explorer("lea")
        visible("lea", 100.0, minutes = 90)
        located()
        viewModel.onFiltersChange(ExplorerFilters(freeFor = FreeForFilter.AT_LEAST_1_H))
        runCurrent()

        sleepFor(45 * minute)
        runCurrent()
        assertEquals(listOf("lea"), state.explorers.map { it.uid })

        viewModel.onResume()
        runCurrent()
        assertEquals(emptyList<NearbyExplorer>(), state.explorers)
      }

  @Test
  fun aFailureSaysSoAndRetryListensAgain() = test {
    explorer("lea")
    visible("lea", 300.0)
    presences.failing = true
    located()
    assertEquals(NearbyExplorersUiState(ExplorersStatus.FAILED), state)
    assertTrue(state.showsLoadError)

    presences.failing = false
    viewModel.onRetry()
    runCurrent()

    assertEquals(listOf("lea"), state.explorers.map { it.uid })
    assertFalse(state.showsLoadError)
    assertEquals(2, presences.asked.size)
  }

  @Test
  fun retryWithoutALocationLooksForItAgain() = test {
    location.location = null
    located()
    location.location = here

    viewModel.onRetry()
    runCurrent()

    assertEquals(ExplorersStatus.LOADED, state.status)
    assertEquals(2, location.calls)
  }

  /** The place [northMeters] north of the user's first position. */
  private fun north(northMeters: Double) = Location(here.lat + northMeters / 111_195.0, here.lng)

  /** Moves the user [northMeters] north of their first position. */
  private fun moveNorth(northMeters: Double) {
    location.location = north(northMeters)
  }

  // The map comes back after a trip: who is near is measured from where the user is now (#914)
  @Test
  fun comingBackAfterMovingListsTheExplorersAroundTheNewPosition() = test {
    explorer("lea")
    explorer("tom")
    visible("lea", 300.0)
    visible("tom", 6_300.0)
    located()
    assertEquals(listOf("lea"), state.explorers.map { it.uid })

    moveNorth(6_000.0)
    located()

    assertEquals(listOf("tom"), state.explorers.map { it.uid })
    assertEquals(north(6_000.0).boundsWithin(NEARBY_RADIUS_METERS), presences.asked.last())
  }

  @Test
  fun aPositionLessThanTheThresholdAwayKeepsTheListing() = test {
    located()

    moveNorth(NearbyExplorersViewModel.MOVED_METERS / 2)
    located()

    assertEquals(2, location.calls)
    assertEquals(1, presences.asked.size)
  }

  @Test
  fun showingTheExplorersModeLooksForThePositionAgain() = test {
    located()
    moveNorth(6_000.0)

    viewModel.onExplorersShown(true)
    runCurrent()

    assertEquals(2, presences.asked.size)
    assertEquals(north(6_000.0).boundsWithin(NEARBY_RADIUS_METERS), presences.asked.last())
  }

  @Test
  fun openingTheListLooksForThePositionAgain() = test {
    located()
    moveNorth(6_000.0)

    viewModel.onListOpened()
    runCurrent()

    assertEquals(2, presences.asked.size)
  }

  // Hiding the mode, or showing it before a first position, has nothing to look again from
  @Test
  fun beforeAFirstPositionNothingIsLookedUpAgain() = test {
    location.location = null
    located()

    viewModel.onExplorersShown(true)
    viewModel.onExplorersShown(false)
    viewModel.onListOpened()
    runCurrent()

    assertEquals(1, location.calls)
    assertEquals(ExplorersStatus.NO_LOCATION, state.status)
  }

  @Test
  fun aLookupThatFindsNoPositionKeepsTheExplorersListed() = test {
    explorer("lea")
    visible("lea", 300.0)
    located()

    location.location = null
    located()

    assertEquals(listOf("lea"), state.explorers.map { it.uid })
    assertEquals(1, presences.asked.size)
  }

  // While it looks again, the explorers stay listed, and a second request starts no other lookup
  @Test
  fun aLookupUnderWayKeepsTheListAndIsNotStartedTwice() = test {
    explorer("lea")
    visible("lea", 300.0)
    located()
    location.gate = CompletableDeferred()

    viewModel.onListOpened()
    viewModel.onListOpened()
    runCurrent()
    assertEquals(ExplorersStatus.LOADED, state.status)
    assertEquals(listOf("lea"), state.explorers.map { it.uid })
    location.gate!!.complete(Unit)
    runCurrent()

    assertEquals(2, location.calls)
  }

  @Test
  fun refusingThePermissionWhileLocatingStopsTheLookup() = test {
    location.gate = CompletableDeferred()
    located()
    assertEquals(ExplorersStatus.LOCATING, state.status)

    located(granted = false)
    location.gate!!.complete(Unit)
    runCurrent()

    assertEquals(ExplorersStatus.NO_LOCATION, state.status)
    assertEquals(emptyList<GeoBounds>(), presences.asked)
  }

  @Test
  fun offlineKeepsTheExplorersLastHeardOfAndSaysSo() = test {
    explorer("lea")
    visible("lea", 300.0)
    located()

    goOffline()

    assertTrue(state.offline)
    assertEquals(ExplorersStatus.LOADED, state.status)
    assertEquals(listOf("lea"), state.explorers.map { it.uid })

    connectivity.online.value = true
    runCurrent()
    assertFalse(state.offline)
  }

  @Test
  fun aFailedListingLoadsAgainOnceBackOnline() = test {
    explorer("lea")
    visible("lea", 300.0)
    presences.failing = true
    located()
    goOffline()
    assertEquals(NearbyExplorersUiState(ExplorersStatus.FAILED, offline = true), state)
    // The offline banner says why instead
    assertFalse(state.showsLoadError)

    presences.failing = false
    connectivity.online.value = true
    runCurrent()

    assertEquals(listOf("lea"), state.explorers.map { it.uid })
    assertEquals(2, presences.asked.size)
  }

  @Test
  fun goingOfflineAndBackDoesNotListenAgainWhenNothingFailed() = test {
    located()

    goOffline()
    connectivity.online.value = true
    runCurrent()

    assertEquals(1, presences.asked.size)
  }

  @Test
  fun asksForTheExplorersStillAvailableWhenItListens() = test {
    presences.failing = true
    advanceTimeBy(5 * minute)
    located()

    presences.failing = false
    advanceTimeBy(10 * minute)
    viewModel.onRetry()
    runCurrent()

    assertEquals(listOf(START + 5 * minute, START + 15 * minute), presences.askedAt)
  }

  @Test
  fun aSecondGrantWhileLocatingDoesNotLookAgain() = test {
    location.gate = CompletableDeferred()
    located()

    located()
    location.gate!!.complete(Unit)
    runCurrent()

    assertEquals(1, location.calls)
    assertEquals(1, presences.asked.size)
    assertEquals(ExplorersStatus.LOADED, state.status)
  }

  /** Collects the chats the view model starts, as they are announced. */
  private fun TestScope.collectStarts(): List<String> {
    val started = mutableListOf<String>()
    backgroundScope.launch { viewModel.chatStarted.collect { started += it } }
    runCurrent()
    return started
  }

  @Test
  fun startingAChatAnnouncesItsIdAndWhoItIsWith() = test {
    val started = collectStarts()

    viewModel.startChat("lea")
    runCurrent()

    assertEquals(listOf(directChatId("me", "lea")), started)
    assertEquals(listOf("me" to "lea"), chats.asked)
    assertFalse(state.startingChat)
    assertNull(state.startChatFailedFor)
  }

  @Test
  fun isStartingWhileTheChatIsBeingOpenedAndIgnoresAnotherTap() = test {
    val started = collectStarts()
    chats.gate = CompletableDeferred()

    viewModel.startChat("lea")
    runCurrent()
    viewModel.startChat("lea")
    viewModel.startChat("noe")
    runCurrent()

    assertTrue(state.startingChat)
    assertEquals(listOf("me" to "lea"), chats.asked)
    chats.gate!!.complete(Unit)
    runCurrent()
    assertFalse(state.startingChat)
    assertEquals(listOf(directChatId("me", "lea")), started)
  }

  @Test
  fun aFailedStartSaysForWhomAndAnnouncesNothing() = test {
    val started = collectStarts()
    fakeChats.forcedFailure = IOException("down")

    viewModel.startChat("lea")
    runCurrent()

    assertEquals("lea", state.startChatFailedFor)
    assertFalse(state.startingChat)
    assertEquals(emptyList<String>(), started)
  }

  @Test
  fun startingAChatOfflineFails() = test {
    val started = collectStarts()
    fakeChats.offline = true

    viewModel.startChat("lea")
    runCurrent()

    assertEquals("lea", state.startChatFailedFor)
    assertEquals(emptyList<String>(), started)
  }

  @Test
  fun tryingAgainClearsTheErrorAtOnceAndCanSucceed() = test {
    val started = collectStarts()
    fakeChats.forcedFailure = IOException("down")
    viewModel.startChat("lea")
    runCurrent()
    fakeChats.forcedFailure = null
    chats.gate = CompletableDeferred()

    viewModel.startChat("lea")
    runCurrent()

    assertNull(state.startChatFailedFor)
    assertTrue(state.startingChat)
    chats.gate!!.complete(Unit)
    runCurrent()
    assertEquals(listOf(directChatId("me", "lea")), started)
    assertNull(state.startChatFailedFor)
  }

  @Test
  fun clearingTheStartForgetsTheError() = test {
    fakeChats.forcedFailure = IOException("down")
    viewModel.startChat("lea")
    runCurrent()

    viewModel.clearChatStart()
    runCurrent()

    assertNull(state.startChatFailedFor)
    assertFalse(state.startingChat)
  }

  @Test
  fun clearingTheStartCancelsTheOneInFlightSoItIsNeverAnnouncedNorFails() = test {
    val started = collectStarts()
    chats.gate = CompletableDeferred()
    viewModel.startChat("lea")
    runCurrent()

    viewModel.clearChatStart()
    runCurrent()
    chats.gate!!.complete(Unit)
    runCurrent()

    assertFalse(state.startingChat)
    assertNull(state.startChatFailedFor)
    assertEquals(emptyList<String>(), started)
  }

  // A repository may report its cancelled call as a failed result instead of throwing
  @Test
  fun aStartCancelledAsAFailedResultIsNotAFailure() = test {
    chats = GatedDirectChats(fakeChats, swallowCancellation = true)
    chats.gate = CompletableDeferred()
    viewModel.startChat("lea")
    runCurrent()

    viewModel.clearChatStart()
    runCurrent()

    assertNull(state.startChatFailedFor)
  }

  // A cancellation the repository reports on its own, while the start is still wanted
  @Test
  fun aCancellationTheStartDidNotAskForIsAFailure() = test {
    fakeChats.forcedFailure = CancellationException("cancelled underneath")
    viewModel.startChat("lea")
    runCurrent()

    assertEquals("lea", state.startChatFailedFor)
    assertFalse(state.startingChat)
  }

  @Test
  fun anotherChatCanBeStartedAfterTheStartWasCleared() = test {
    val started = collectStarts()
    chats.gate = CompletableDeferred()
    viewModel.startChat("lea")
    runCurrent()
    viewModel.clearChatStart()
    chats.gate = null

    viewModel.startChat("noe")
    runCurrent()

    assertEquals(listOf(directChatId("me", "noe")), started)
  }

  @Test
  fun aChatStartedWhileNobodyListensIsNotAnnouncedLater() = test {
    viewModel.startChat("lea")
    runCurrent()

    val started = collectStarts()

    assertEquals(emptyList<String>(), started)
  }

  @Test
  fun theStartingAndTheErrorSurviveTheSearchChanging() = test {
    fakeChats.forcedFailure = IOException("down")
    located()
    viewModel.startChat("lea")
    runCurrent()

    viewModel.onRetry()
    runCurrent()

    assertEquals("lea", state.startChatFailedFor)
  }

  /**
   * The shared [FakePresenceRepository], recording the areas the view model asks about and the
   * times it asks at. While [failing], a new listener fails instead; until [gate] completes,
   * listeners don't answer yet.
   */
  private class WatchedPresences(private val presences: FakePresenceRepository) :
      PresenceRepository by presences {
    val asked = mutableListOf<GeoBounds>()
    val askedAt = mutableListOf<Long>()
    var failing = false
    var gate: CompletableDeferred<Unit>? = null

    override fun observeNearby(bounds: GeoBounds, now: Long): Flow<List<ExplorerPresence>> {
      asked += bounds
      askedAt += now
      if (failing) return flow { throw IOException("offline") }
      return flow {
        gate?.await()
        emitAll(presences.observeNearby(bounds, now))
      }
    }
  }

  /** [delegate], whose open chats can't be read. */
  private class BrokenChats(delegate: DirectChatRepository) : DirectChatRepository by delegate {
    override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> = flow {
      throw IOException("Offline, and nothing cached")
    }
  }

  private companion object {
    /** When each test starts, in epoch milliseconds. */
    const val START = 1_764_250_000_000L
  }
}
