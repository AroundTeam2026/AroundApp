// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.party.createdParty
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxPartyRepositoryTest {
  private var time = 5_000L
  private val duo = testQuest(minPartySize = 2).copy(exactPartySize = true)
  private val world =
      SandboxWorld(
          now = { time },
          initial = SandboxSnapshot(quests = listOf(testQuest("big"), duo)),
      )
  private val parties = SandboxPartyRepository(world)

  /** A booking of [questId] made by "ada". */
  private fun book(questId: String = "big") =
      world.book(newPendingReservation(questId, "venue", "Ada", slotStart = 0L), "ada").getOrThrow()

  private fun assertRefused(result: Result<*>) =
      assertTrue("$result", result.exceptionOrNull() is IllegalStateException)

  @Test
  fun joiningAndLeavingReachWhoeverWatchesTheParty() = runTest {
    val id = book()
    val creator = world.state.value.members.single()
    val members = emissionsOf(parties.observeMembers(id))
    val own = emissionsOf(parties.observeMembership(id, "bob"))

    time = 6_000L
    assertEquals(Result.success(WriteConfirmation.CONFIRMED), parties.join(id, "bob"))
    time = 7_000L
    assertEquals(Result.success(Unit), parties.withdraw(id, "bob"))

    val joined = PartyMember(id, "bob", PartyMemberStatus.JOINED, 6_000L, 6_000L)
    val left = joined.copy(status = PartyMemberStatus.WITHDRAWN, updatedAt = 7_000L)
    assertEquals(listOf(null, joined, left), own)
    assertEquals(listOf(listOf(creator), listOf(creator, joined), listOf(creator, left)), members)
  }

  // Otherwise the app would take them for the one who made the booking
  @Test
  fun joiningInTheBookingsOwnMillisecondDoesntMakeOneItsCreator() = runTest {
    val id = book()

    parties.join(id, "bob").getOrThrow()

    val now = world.state.value
    assertFalse(now.member(id, "bob")!!.createdParty(now.reservation(id)))
    assertTrue(parties.withdraw(id, "bob").isSuccess)
  }

  @Test
  fun nobodyJoinsTwiceEvenAfterLeaving() = runTest {
    val id = book()
    parties.join(id, "bob").getOrThrow()
    assertRefused(parties.join(id, "bob"))

    parties.withdraw(id, "bob").getOrThrow()

    assertRefused(parties.join(id, "bob"))
    assertRefused(parties.withdraw(id, "bob"))
  }

  @Test
  fun aFullPartyTakesNobodyUntilSomeoneLeaves() = runTest {
    val id = book(duo.id)
    parties.join(id, "bob").getOrThrow()
    assertRefused(parties.join(id, "eve"))

    parties.withdraw(id, "bob").getOrThrow()

    assertTrue(parties.join(id, "eve").isSuccess)
  }

  @Test
  fun onlyAPendingBookingCanBeJoinedButAnApprovedOneCanBeLeft() = runTest {
    val id = book()
    parties.join(id, "bob").getOrThrow()
    parties.join(id, "eve").getOrThrow()
    world.approveBooking(id).getOrThrow()

    assertRefused(parties.join(id, "zoe"))
    assertTrue(parties.withdraw(id, "bob").isSuccess)

    world.changeBooking(id, ReservationStatus.CANCELLED).getOrThrow()
    assertRefused(parties.withdraw(id, "eve"))
  }

  @Test
  fun theCreatorCantLeaveTheirOwnParty() = runTest {
    val id = book()
    val before = world.state.value

    assertRefused(parties.withdraw(id, "ada"))

    assertEquals(before, world.state.value)
  }

  @Test
  fun aMissingBookingOrMembershipIsReportedAsMissing() = runTest {
    val id = book()

    listOf(parties.join("missing", "bob"), parties.withdraw(id, "bob")).forEach {
      assertTrue("$it", it.exceptionOrNull() is NoSuchElementException)
    }
  }
}
