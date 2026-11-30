// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests [FakePresenceRepository] against the [PresenceRepository] contract. */
class FakePresenceRepositoryTest {
  private var clock = START
  private val repository = FakePresenceRepository(now = { clock })

  private suspend fun own(uid: String) = repository.observeOwn(uid).first()

  private suspend fun nearby(at: Long = START) = repository.observeNearby(AROUND_EPFL, at).first()

  @Test
  fun show_storesThePresenceRoundedAtTheTimeOfTheShow() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()

        assertEquals(ExplorerPresence(ALICE, EPFL_ROUNDED, UNTIL, START), own(ALICE))
      }

  @Test
  fun show_again_replacesTheEarlierPresence() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()
        clock += 60_000
        repository.show(ALICE, ROLEX, UNTIL + 3_600_000).getOrThrow()

        val replaced = ExplorerPresence(ALICE, ROLEX, UNTIL + 3_600_000, clock)
        assertEquals(replaced, own(ALICE))
        assertEquals(listOf(replaced), nearby())
      }

  @Test
  fun hide_deletesThePresence() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()

        repository.hide(ALICE).getOrThrow()

        assertNull(own(ALICE))
        assertEquals(emptyList<ExplorerPresence>(), nearby())
      }

  @Test
  fun hide_ofAnExplorerNotShown_succeeds() =
      runBlocking<Unit> { assertTrue(repository.hide(ALICE).isSuccess) }

  @Test
  fun observeOwn_ofAnExplorerNeverShown_isNull() = runBlocking<Unit> { assertNull(own(ALICE)) }

  @Test
  fun observeOwn_stillEmitsAPresencePastItsAvailableUntil() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()
        clock = UNTIL + 1

        assertEquals(UNTIL, own(ALICE)?.availableUntil)
      }

  @Test
  fun observeOwn_followsShowAndHide() =
      runBlocking<Unit> {
        withTimeout(TIMEOUT_MS) {
          val emissions = Channel<ExplorerPresence?>(Channel.UNLIMITED)
          val collector =
              launch(start = CoroutineStart.UNDISPATCHED) {
                repository.observeOwn(ALICE).collect(emissions::send)
              }

          assertNull(emissions.receive())
          repository.show(ALICE, EPFL, UNTIL).getOrThrow()
          assertEquals(EPFL_ROUNDED, emissions.receive()?.location)
          repository.hide(ALICE).getOrThrow()
          assertNull(emissions.receive())

          collector.cancel()
        }
      }

  @Test
  fun observeNearby_returnsOnlyTheExplorersInTheBounds() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()
        repository.show(BOB, GENEVA, UNTIL).getOrThrow()

        assertEquals(listOf(ALICE), nearby().map { it.uid })
      }

  @Test
  fun observeNearby_leavesOutExplorersNoLongerAvailableAtNow() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()
        repository.show(BOB, ROLEX, UNTIL + 1).getOrThrow()

        assertEquals(listOf(ALICE, BOB), nearby(at = UNTIL - 1).map { it.uid })
        assertEquals(listOf(BOB), nearby(at = UNTIL).map { it.uid })
      }

  @Test
  fun forcedFailure_failsShowAndHideAndChangesNothing() =
      runBlocking<Unit> {
        repository.show(ALICE, EPFL, UNTIL).getOrThrow()
        val failure = IOException("offline")
        repository.forcedFailure = failure

        assertEquals(failure, repository.show(BOB, ROLEX, UNTIL).exceptionOrNull())
        assertEquals(failure, repository.hide(ALICE).exceptionOrNull())
        assertEquals(listOf(ALICE), nearby().map { it.uid })
      }

  private companion object {
    const val ALICE = "alice"
    const val BOB = "bob"
    const val TIMEOUT_MS = 5_000L

    /** 30 November 2026, 15:00 UTC. */
    const val START = 1_796_050_800_000L
    /** Two hours after [START]. */
    const val UNTIL = START + 7_200_000L

    val EPFL = Location(46.519962, 6.633597)
    val EPFL_ROUNDED = Location(46.52, 6.6336)
    /** Already at [PRESENCE_LOCATION_DECIMALS] decimals, so stored as it is. */
    val ROLEX = Location(46.5185, 6.5682)
    val GENEVA = Location(46.2044, 6.1432)
    val AROUND_EPFL = GeoBounds(south = 46.50, west = 6.55, north = 46.54, east = 6.66)
  }
}
