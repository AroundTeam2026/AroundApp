// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.ExplorerPresence
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel.Companion.NEARBY_RADIUS_METERS
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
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

  private val viewModel by lazy {
    NearbyExplorersViewModel(
        explorerUid = "me",
        locationRepository = location,
        presenceRepository = presences,
        userRepository = users,
        connectivityRepository = connectivity,
        clock = { START + dispatcher.scheduler.currentTime },
    )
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
  fun aFailureSaysSoAndRetryListensAgain() = test {
    explorer("lea")
    visible("lea", 300.0)
    presences.failing = true
    located()
    assertEquals(NearbyExplorersUiState(ExplorersStatus.FAILED), state)

    presences.failing = false
    viewModel.onRetry()
    runCurrent()

    assertEquals(listOf("lea"), state.explorers.map { it.uid })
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

  @Test
  fun theUserIsLocatedOnlyOnce() = test {
    located()

    located()

    assertEquals(1, location.calls)
    assertEquals(1, presences.asked.size)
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

  private companion object {
    /** When each test starts, in epoch milliseconds. */
    const val START = 1_764_250_000_000L
  }
}
