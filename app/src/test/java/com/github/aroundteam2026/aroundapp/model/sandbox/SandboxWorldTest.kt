// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.User
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What this flow emits from now until the test ends, added to the list as it comes. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> TestScope.emissionsOf(flow: Flow<T>): List<T> =
    mutableListOf<T>().also { emitted ->
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect(emitted::add) }
    }

class SandboxWorldTest {
  private val start = SandboxSnapshot(venues = listOf(testVenue()), quests = listOf(testQuest()))

  @Test
  fun aWorldStartsWithWhatItIsGiven() {
    assertEquals(SandboxSnapshot(), SandboxWorld().state.value)
    assertEquals(start, SandboxWorld(initial = start).state.value)
  }

  @Test
  fun aWorldRefusesToStartWithTwoOfTheSameId() {
    val user = User("u", "Ada", role = null, createdAt = 0L)
    val member = PartyMember("r", "u", PartyMemberStatus.JOINED, joinedAt = 0L, updatedAt = 0L)
    val booking = newPendingReservation("quest", "venue", "Ada", slotStart = 0L)
    listOf(
            SandboxSnapshot(members = listOf(member, member.copy(joinedAt = 1L))),
            SandboxSnapshot(reservations = listOf(booking, booking.copy(explorerName = "Bob"))),
            SandboxSnapshot(users = listOf(user, user)),
            SandboxSnapshot(venues = listOf(testVenue(), testVenue(name = "Other"))),
            SandboxSnapshot(quests = listOf(testQuest(), testQuest(title = "Other"))),
        )
        .forEach {
          assertThrows(IllegalArgumentException::class.java) { SandboxWorld(initial = it) }
        }
  }

  // Else a new quest could get the id of an initial one, and an update would change both
  @Test
  fun aWorldRefusesToStartWithAnIdItCouldGive() {
    val id = SandboxWorld().newId()

    assertThrows(IllegalArgumentException::class.java) {
      SandboxWorld(initial = SandboxSnapshot(quests = listOf(testQuest(id = id))))
    }
  }

  @Test
  fun twoWorldsGiveTheSameIdsInTheSameOrder() {
    val ids = List(2) { SandboxWorld().run { List(3) { newId() } } }

    assertEquals(ids[0], ids[1])
    assertEquals(3, ids[0].distinct().size)
  }

  @Test
  fun aRefusedWriteStoresNothingAndFailsWithItsReason() {
    val world = SandboxWorld(initial = start)

    val result = world.write { throw IllegalStateException("refused") }

    assertEquals("refused", result.exceptionOrNull()?.message)
    assertEquals(start, world.state.value)
  }

  // The actors of a tutorial write to the world while the user does
  @Test
  fun writesAtTheSameTimeAreAllKept() {
    val world = SandboxWorld()
    val barrier = CyclicBarrier(THREADS)

    List(THREADS) { thread ->
          thread {
            barrier.await()
            repeat(WRITES) { n ->
              world.write { it.copy(venues = it.venues + testVenue(id = "$thread-$n")) }
            }
          }
        }
        .forEach { it.join() }

    assertEquals(THREADS * WRITES, world.state.value.venues.distinctBy { it.id }.size)
  }

  @Test
  fun aChangeOfOneKindDoesntEmitToTheScreensReadingAnother() = runTest {
    val world = SandboxWorld(initial = start)
    val venues = emissionsOf(SandboxVenueRepository(world).observeVenues(setOf("venue")))
    val quests = emissionsOf(SandboxQuestRepository(world).observeActiveQuests())

    assertTrue(SandboxVenueRepository(world).setName("venue", "Renamed").isSuccess)

    assertEquals(listOf("Café Lumen", "Renamed"), venues.map { it.single().name })
    assertEquals(1, quests.size)
  }

  private companion object {
    const val THREADS = 4
    const val WRITES = 50
  }
}
