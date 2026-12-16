// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

import androidx.lifecycle.viewmodel.CreationExtras
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityPreset.ALL_DAY
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityPreset.ONE_HOUR
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityPreset.THIRTY_MINUTES
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityPreset.THREE_HOURS
import java.io.IOException
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VisibilityViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val presence = WatchedPresences(FakePresenceRepository())
  private val locations = FakeLocationRepository(VISIBILITY_TEST_LOCATION)
  private val connectivity = FakeConnectivityRepository()

  /** How long the phone slept: the clock moved on that much more, but no `delay` noticed. */
  private var slept = 0L

  /** The card on screen, collecting the state; cancelling it turns the screen off. */
  private var screen: Job? = null

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  /** The card's ViewModel at [at] (15:00 by default) and on the virtual clock, on screen. */
  private fun TestScope.model(at: Long = AFTERNOON) =
      VisibilityViewModel(
              VISIBILITY_TEST_UID,
              presence,
              locations,
              connectivity,
              clock = { at + testScheduler.currentTime + slept },
              zone = ZONE,
          )
          .also { watch(it) }

  /** Puts [model]'s card on screen, which collects its state. */
  private fun TestScope.watch(model: VisibilityViewModel) {
    screen = backgroundScope.launch { model.state.collect {} }
  }

  /** The card's ViewModel, opened at [at] and once it read its visibility. */
  private fun TestScope.open(at: Long = AFTERNOON): VisibilityViewModel {
    val model = model(at)
    runCurrent()
    return model
  }

  @Test
  fun itLoadsThenOffersThePresetsButNotExtraTime() =
      runTest(dispatcher) {
        val model = model()
        assertTrue(model.state.value.loading)

        runCurrent()

        val state = model.state.value
        assertFalse(state.loading)
        assertNull(state.visibleUntil)
        assertEquals(listOf(THIRTY_MINUTES, ONE_HOUR, THREE_HOURS, ALL_DAY), state.presets)
        assertFalse(state.canExtend)
        assertNull(state.error)
      }

  @Test
  fun eachPresetSharesTheCurrentLocationUntilItsEnd() =
      runTest(dispatcher) {
        val model = open()

        for (preset in listOf(THIRTY_MINUTES, ONE_HOUR, THREE_HOURS)) {
          model.show(preset)
          runCurrent()
        }

        assertEquals(
            listOf(30 * MINUTE, HOUR, 3 * HOUR).map {
              Shown(VISIBILITY_TEST_UID, VISIBILITY_TEST_LOCATION, AFTERNOON + it)
            },
            presence.shown,
        )
        assertEquals(AFTERNOON + 3 * HOUR, model.state.value.visibleUntil)
        assertFalse(model.state.value.busy)
      }

  @Test
  fun allDayEndsAtMidnight() =
      runTest(dispatcher) {
        val model = open()

        model.show(ALL_DAY)
        runCurrent()

        assertEquals(listOf(MIDNIGHT), presence.shown.map { it.until })
        assertEquals(MIDNIGHT, model.state.value.visibleUntil)
      }

  @Test
  fun allDayIsNotOfferedFromElevenPm() =
      runTest(dispatcher) {
        val model = open(at = ELEVEN_PM)

        model.show(ALL_DAY)
        runCurrent()

        assertEquals(listOf(THIRTY_MINUTES, ONE_HOUR, THREE_HOURS), model.state.value.presets)
        assertTrue(presence.shown.isEmpty())
        assertFalse(model.state.value.busy)
      }

  @Test
  fun allDayStopsBeingOfferedAtElevenPmWhileTheCardIsOpen() =
      runTest(dispatcher) {
        val model = open(at = ELEVEN_PM - MINUTE)
        assertTrue(ALL_DAY in model.state.value.presets)

        advanceTimeBy(MINUTE + 1)

        assertFalse(ALL_DAY in model.state.value.presets)
      }

  @Test
  fun aCustomTimeEndsWhenItNextComesTodayOrTomorrow() =
      runTest(dispatcher) {
        val model = open()

        model.showUntil(LocalTime.of(18, 30))
        runCurrent()
        model.showUntil(LocalTime.of(9, 0))
        runCurrent()

        assertEquals(
            listOf(at(day = 27, hour = 18, minute = 30), at(day = 28, hour = 9)),
            presence.shown.map { it.until },
        )
      }

  @Test
  fun aCustomTimeADayAheadStaysUnderTheLimit() =
      runTest(dispatcher) {
        val model = open()

        model.showUntil(LocalTime.of(15, 0))
        runCurrent()

        assertEquals(listOf(AFTERNOON + LIMIT - MINUTE), presence.shown.map { it.until })
      }

  @Test
  fun plusThirtyMinutesAddsToTheEndAtTheCurrentLocation() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON + HOUR)
        locations.preciseLocation = MOVED
        val model = open()
        assertTrue(model.state.value.canExtend)

        model.extend()
        runCurrent()

        assertEquals(
            listOf(Shown(VISIBILITY_TEST_UID, MOVED, AFTERNOON + HOUR + 30 * MINUTE)),
            presence.shown,
        )
        assertEquals(AFTERNOON + HOUR + 30 * MINUTE, model.state.value.visibleUntil)
      }

  @Test
  fun plusThirtyMinutesIsOfferedOnlyOnceItFitsUnderTheLimit() =
      runTest(dispatcher) {
        // +30 min would end 10 minutes past the limit, so it fits 10 minutes from now
        visibleUntil(AFTERNOON + LIMIT - MINUTE - 20 * MINUTE)
        val model = open()

        model.extend()
        runCurrent()
        assertFalse(model.state.value.canExtend)
        assertTrue(presence.shown.isEmpty())

        advanceTimeBy(10 * MINUTE + 1)

        assertTrue(model.state.value.canExtend)
      }

  @Test
  fun hideMeHidesTheExplorer() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON + HOUR)
        val model = open()
        assertEquals(AFTERNOON + HOUR, model.state.value.visibleUntil)

        model.hide()
        runCurrent()

        assertEquals(listOf(VISIBILITY_TEST_UID), presence.hidden)
        assertNull(model.state.value.visibleUntil)
        assertFalse(model.state.value.canExtend)
      }

  @Test
  fun theExplorerIsHiddenOnceTheirTimePassesWithoutANewRead() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON + MINUTE)
        val model = open()
        assertEquals(AFTERNOON + MINUTE, model.state.value.visibleUntil)

        advanceTimeBy(MINUTE + 1)

        assertNull(model.state.value.visibleUntil)
        assertFalse(model.state.value.canExtend)
        assertEquals(
            listOf(THIRTY_MINUTES, ONE_HOUR, THREE_HOURS, ALL_DAY),
            model.state.value.presets,
        )
      }

  @Test
  fun afterThePhoneSleptPastTheEndTheCardShowsHiddenWhenItIsBack() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON + HOUR)
        val model = open()

        screen?.cancel()
        advanceTimeBy(VisibilityViewModel.STOP_TIMEOUT_MS + 1)
        slept = 2 * HOUR
        watch(model)
        runCurrent()

        assertNull(model.state.value.visibleUntil)
      }

  @Test
  fun aDocumentWhoseTimeHasPassedCountsAsHidden() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON - 1)

        assertNull(open().state.value.visibleUntil)
      }

  @Test
  fun withoutALocationItSaysSoAndSharesNothing() =
      runTest(dispatcher) {
        // e.g. only approximate location allowed, which isn't enough to meet up
        locations.preciseLocation = null
        val model = open()

        model.show(ONE_HOUR)
        runCurrent()

        assertEquals(VisibilityError.NO_LOCATION, model.state.value.error)
        assertTrue(presence.shown.isEmpty())
      }

  @Test
  fun offlineShowingAddingTimeAndHidingAreUnavailable() =
      runTest(dispatcher) {
        connectivity.online.value = false
        visibleUntil(AFTERNOON + HOUR)
        val model = open()

        model.show(THREE_HOURS)
        model.showUntil(LocalTime.of(20, 0))
        model.extend()
        model.hide()
        advanceTimeBy(OFFLINE_HINT_DELAY_MS + 1)

        assertTrue(model.state.value.offline)
        assertTrue(presence.shown.isEmpty())
        assertTrue(presence.hidden.isEmpty())
        assertEquals(0, locations.preciseCalls)
      }

  @Test
  fun aFailedShowSaysSoAndRetryShowsAgain() =
      runTest(dispatcher) {
        presence.fake.forcedFailure = IOException("unreachable")
        val model = open()

        model.show(THREE_HOURS)
        runCurrent()
        assertEquals(VisibilityError.SHOW_FAILED, model.state.value.error)
        assertNull(model.state.value.visibleUntil)

        presence.fake.forcedFailure = null
        model.retry()
        runCurrent()

        assertEquals(2, presence.shown.size)
        assertNull(model.state.value.error)
        assertEquals(AFTERNOON + 3 * HOUR, model.state.value.visibleUntil)
      }

  @Test
  fun retryingAllDayFromElevenPmClearsTheErrorWithoutSharing() =
      runTest(dispatcher) {
        presence.fake.forcedFailure = IOException("unreachable")
        val model = open(at = ELEVEN_PM - MINUTE)
        model.show(ALL_DAY)
        runCurrent()
        assertEquals(VisibilityError.SHOW_FAILED, model.state.value.error)

        presence.fake.forcedFailure = null
        advanceTimeBy(MINUTE)
        model.retry()
        runCurrent()

        assertNull(model.state.value.error)
        assertEquals(1, presence.shown.size)
        assertNull(model.state.value.visibleUntil)
      }

  @Test
  fun aFailedHideSaysSoAndRetryHidesAgain() =
      runTest(dispatcher) {
        visibleUntil(AFTERNOON + HOUR)
        presence.fake.forcedFailure = IOException("unreachable")
        val model = open()

        model.hide()
        runCurrent()
        assertEquals(VisibilityError.HIDE_FAILED, model.state.value.error)
        assertEquals(AFTERNOON + HOUR, model.state.value.visibleUntil)

        presence.fake.forcedFailure = null
        model.retry()
        runCurrent()

        assertEquals(listOf(VISIBILITY_TEST_UID, VISIBILITY_TEST_UID), presence.hidden)
        assertNull(model.state.value.error)
        assertNull(model.state.value.visibleUntil)
      }

  @Test
  fun whenItsVisibilityCantBeReadRetryReadsItAgain() =
      runTest(dispatcher) {
        presence.readFailure = IOException("unreachable")
        val model = open()
        assertEquals(VisibilityError.LOAD_FAILED, model.state.value.error)
        assertFalse(model.state.value.loading)

        presence.readFailure = null
        visibleUntil(AFTERNOON + HOUR)
        model.retry()
        runCurrent()

        assertNull(model.state.value.error)
        assertEquals(AFTERNOON + HOUR, model.state.value.visibleUntil)
      }

  @Test
  fun tapsWhileAChangeIsSentAreIgnored() =
      runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        presence.gate = gate
        val model = open()

        model.show(ONE_HOUR)
        runCurrent()
        assertTrue(model.state.value.busy)
        model.show(THREE_HOURS)
        model.hide()
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf(AFTERNOON + HOUR), presence.shown.map { it.until })
        assertTrue(presence.hidden.isEmpty())
        assertFalse(model.state.value.busy)
      }

  @Test
  fun theFactoryBuildsTheViewModel() {
    val factory =
        VisibilityViewModel.factory(
            TestAppContainer(
                presences = presence.fake,
                locations = locations,
                connectivity = connectivity,
            ),
            VISIBILITY_TEST_UID,
        )

    val model = factory.create(VisibilityViewModel::class.java, CreationExtras.Empty)

    assertTrue(model.state.value.loading)
  }

  /** Makes the explorer visible until [until], as if they had chosen it earlier. */
  private suspend fun visibleUntil(until: Long) =
      presence.fake.show(VISIBILITY_TEST_UID, VISIBILITY_TEST_LOCATION, until).getOrThrow()

  private data class Shown(val uid: String, val location: Location, val until: Long)

  /**
   * The shared [FakePresenceRepository], recording what the ViewModel shows and hides. Until [gate]
   * completes, [show] doesn't answer; while [readFailure] is set, [observeOwn] fails.
   */
  private class WatchedPresences(val fake: FakePresenceRepository) : PresenceRepository by fake {
    val shown = mutableListOf<Shown>()
    val hidden = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null
    var readFailure: Exception? = null

    override suspend fun show(uid: String, location: Location, availableUntil: Long): Result<Unit> {
      gate?.await()
      shown += Shown(uid, location, availableUntil)
      return fake.show(uid, location, availableUntil)
    }

    override suspend fun hide(uid: String): Result<Unit> {
      hidden += uid
      return fake.hide(uid)
    }

    override fun observeOwn(uid: String) = flow {
      readFailure?.let { throw it }
      emitAll(fake.observeOwn(uid))
    }
  }

  private companion object {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val LIMIT = MAX_PRESENCE_HOURS * HOUR
    val MOVED = Location(46.5210, 6.5700)
    val ZONE: ZoneId = ZoneId.of("Europe/Zurich")

    /** [hour]:[minute] on [day] November 2026, in [ZONE]. */
    fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, ZONE).toInstant().toEpochMilli()

    val AFTERNOON = at(day = 27, hour = 15)
    val ELEVEN_PM = at(day = 27, hour = 23)
    val MIDNIGHT = at(day = 28, hour = 0)
  }
}
