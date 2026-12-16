// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertTrue

/** What this flow emits from now until the test ends, added to the list as it comes. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> TestScope.emissionsOf(flow: Flow<T>): List<T> =
    mutableListOf<T>().also { emitted ->
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect(emitted::add) }
    }

/** The booking of [questId] at [venueId] an explorer named Ada asks for, as the app writes it. */
internal fun adasBooking(questId: String = "quest", venueId: String = "venue"): Reservation =
    newPendingReservation(questId, venueId, explorerName = "Ada", slotStart = 1_000L)

/** Asserts that the world refused the write of [result], as against its rules. */
internal fun assertRefused(result: Result<*>) =
    assertTrue("$result", result.exceptionOrNull() is IllegalStateException)
