// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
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

/**
 * A world where the venue "venue" approved "ada"'s booking of a quest asking for [proofType], and
 * the booking's id. "bob" is in the party too.
 */
internal fun approvedBooking(
    proofType: ProofType = ProofType.TEXT,
    now: () -> Long = { 1_000L },
): Pair<SandboxWorld, String> {
  val quests = listOf(testQuest(proofType = proofType))
  val world = SandboxWorld(now, SandboxSnapshot(quests = quests))
  val id = world.book(adasBooking(), "ada").getOrThrow()
  world.joinParty(id, "bob").getOrThrow()
  world.approveBooking(id).getOrThrow()
  return world to id
}
