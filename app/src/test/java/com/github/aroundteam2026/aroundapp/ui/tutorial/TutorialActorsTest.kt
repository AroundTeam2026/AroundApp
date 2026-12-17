// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.adasBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.approveBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.sandbox.declineBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.joinParty
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The actors for bookings, played on their own in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class TutorialActorsTest {
  private val party = listOf("bea", "cy", "dee").map { User(it, it.uppercase(), Role.EXPLORER, 0L) }

  private fun TestScope.worldOf(vararg quests: Quest) =
      SandboxWorld(
          now = { testScheduler.currentTime },
          initial = SandboxSnapshot(users = party, quests = quests.toList()),
      )

  /** Starts the one actor [add] writes on [world], until the test ends. */
  private fun TestScope.play(world: SandboxWorld, add: ActorsBuilder.() -> Unit) {
    val actor = ActorsBuilder().apply(add).actors.single()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { actor.play(world) }
  }

  /** Lets [DELAY] pass, and what is due then run. */
  private fun TestScope.waitTheDelay() {
    advanceTimeBy(DELAY)
    runCurrent()
  }

  private fun SandboxWorld.reservations(): List<Reservation> = state.value.reservations

  private fun SandboxWorld.statusOf(id: String) = reservations().single { it.id == id }.status

  private fun SandboxWorld.membersOf(id: String) =
      state.value.members.filter { it.reservationId == id }.map { it.uid }

  @Test
  fun theVenueApprovesAPendingBookingOnceItsDelayHasPassed() = runTest {
    val world = worldOf(testQuest())
    play(world) { venueApprovesBookings(after = DELAY) }
    val booking = world.book(adasBooking(), creatorUid = "ada").getOrThrow()

    advanceTimeBy(DELAY)
    assertEquals(ReservationStatus.PENDING, world.statusOf(booking))
    runCurrent()

    assertEquals(ReservationStatus.APPROVED, world.statusOf(booking))
  }

  @Test
  fun theVenueApprovesABookingOnceItsPartyIsBigEnough() = runTest {
    val world = worldOf(testQuest(minPartySize = 2))
    play(world) { venueApprovesBookings(after = DELAY) }
    val booking = world.book(adasBooking(), creatorUid = "ada").getOrThrow()
    waitTheDelay()
    assertEquals(ReservationStatus.PENDING, world.statusOf(booking))

    world.joinParty(booking, "bea").getOrThrow()
    waitTheDelay()

    assertEquals(ReservationStatus.APPROVED, world.statusOf(booking))
  }

  @Test
  fun aPartyBooksAnActiveQuestOnceWithAsManyAsItNeeds() = runTest {
    val world = worldOf(testQuest(minPartySize = 2))
    play(world) { partyBooks(after = DELAY, members = party.map { it.uid }) }

    advanceTimeBy(DELAY)
    assertTrue(world.reservations().isEmpty())
    runCurrent()
    waitTheDelay()

    val booking = world.reservations().single()
    assertEquals(ReservationStatus.PENDING, booking.status)
    assertEquals("BEA", booking.explorerName)
    assertEquals(listOf("bea", "cy"), world.membersOf(booking.id))
  }

  @Test
  fun aPartyFillsInFriendsWhenTheQuestAsksForMorePeople() = runTest {
    val world = worldOf(testQuest(minPartySize = 5))
    play(world) { partyBooks(after = DELAY, members = party.map { it.uid }) }

    waitTheDelay()

    val booking = world.reservations().single().id
    assertEquals(
        listOf("bea", "cy", "dee", "bea-friend-3", "bea-friend-4"),
        world.membersOf(booking),
    )
    assertTrue(world.approveBooking(booking).isSuccess)
  }

  @Test
  fun aPartyBooksAgainAfterTheVenueDeclines() = runTest {
    val world = worldOf(testQuest())
    play(world) { partyBooks(after = DELAY, members = listOf("bea")) }
    waitTheDelay()

    world.declineBooking(world.reservations().single().id).getOrThrow()
    waitTheDelay()

    assertEquals(
        listOf(ReservationStatus.REJECTED, ReservationStatus.PENDING),
        world.reservations().map { it.status },
    )
  }

  @Test
  fun aPartyBooksOnlyActiveQuestsWithNoBooking() = runTest {
    val world =
        worldOf(
            testQuest(id = "draft", status = QuestStatus.DRAFT),
            testQuest(id = "booked"),
            testQuest(id = "free"),
        )
    world.book(adasBooking(questId = "booked"), creatorUid = "ada").getOrThrow()
    play(world) { partyBooks(after = DELAY, members = listOf("bea")) }

    waitTheDelay()

    assertEquals(listOf("booked", "free"), world.reservations().map { it.questId })
  }

  @Test
  fun aPartyWhoseCreatorTheWorldDoesntKnowBooksWithNoName() = runTest {
    val world = worldOf(testQuest())
    play(world) { partyBooks(after = DELAY, members = listOf("stranger")) }

    waitTheDelay()

    assertEquals("", world.reservations().single().explorerName)
  }

  @Test
  fun aPartyCantBookAQuestThatIsMissingOrNotActive() = runTest {
    val world = worldOf(testQuest(id = "draft", status = QuestStatus.DRAFT))

    assertTrue(
        world.bookWithParty("missing", listOf("bea")).exceptionOrNull() is NoSuchElementException
    )
    assertTrue(
        world.bookWithParty("draft", listOf("bea")).exceptionOrNull() is IllegalStateException
    )
    assertTrue(world.reservations().isEmpty())
  }

  @Test
  fun aPartyBooksAQuestOnceItIsPublished() = runTest {
    val world = worldOf(testQuest(status = QuestStatus.DRAFT))
    play(world) { partyBooks(after = DELAY, members = listOf("bea")) }
    waitTheDelay()

    world.publishEveryQuest()
    waitTheDelay()

    assertEquals("bea", world.membersOf(world.reservations().single().id).single())
  }

  @Test
  fun aPartyDoesntBookAQuestRemovedBeforeItsDelayEnds() = runTest {
    val world = worldOf(testQuest())
    play(world) { partyBooks(after = DELAY, members = listOf("bea")) }

    world.write { it.copy(quests = emptyList()) }
    waitTheDelay()

    assertTrue(world.reservations().isEmpty())
  }

  @Test
  fun aPartyNeedsItsCreator() {
    assertThrows(IllegalArgumentException::class.java) {
      ActorsBuilder().partyBooks(after = DELAY, members = emptyList())
    }
  }

  private fun SandboxWorld.publishEveryQuest() = write { world ->
    world.copy(quests = world.quests.map { it.copy(status = QuestStatus.ACTIVE) })
  }

  private companion object {
    val DELAY = 2.seconds
  }
}
