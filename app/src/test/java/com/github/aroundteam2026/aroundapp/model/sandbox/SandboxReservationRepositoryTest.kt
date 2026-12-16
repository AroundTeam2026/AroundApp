// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.party.PartyCodeNotFoundException
import com.github.aroundteam2026.aroundapp.model.party.createdParty
import com.github.aroundteam2026.aroundapp.model.party.isPartyCode
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.PartyPreview
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxReservationRepositoryTest {
  private var time = 5_000L
  private val solo = testQuest(id = "solo", venueId = "cafe")
  private val duo = testQuest(id = "duo", venueId = "cafe", minPartySize = 2)
  private val draft = testQuest(id = "draft", venueId = "cafe", status = QuestStatus.DRAFT)
  private val world =
      SandboxWorld(now = { time }, initial = SandboxSnapshot(quests = listOf(solo, duo, draft)))
  private val reservations = SandboxReservationRepository(world)

  private fun booking(questId: String = "solo", venueId: String = "cafe") =
      newPendingReservation(questId, venueId, "Ada", slotStart = 1_000L)

  private suspend fun book(questId: String = "solo", uid: String = "ada") =
      reservations.createReservation(booking(questId), uid).getOrThrow()

  private fun stored(id: String) = world.state.value.reservation(id)

  @Test
  fun aNewBookingIsPendingWithItsOwnIdTimeAndCodeWhateverItWasGiven() = runTest {
    val given =
        booking()
            .copy(
                id = "ignored",
                status = ReservationStatus.APPROVED,
                partyCode = "ignored",
                approvedAt = 1L,
                pendingWrite = true,
            )

    val id = reservations.createReservation(given, "ada").getOrThrow()

    assertEquals(booking().copy(id = id, createdAt = 5_000L, partyCode = "TRY222"), stored(id))
  }

  // How the app tells who made a booking, to offer "Cancel" rather than "Leave"
  @Test
  fun theCreatorJoinsAtTheBookingsOwnTimeAsTheClockMovesOn() = runTest {
    val ticking = SandboxWorld(now = { time++ }, initial = world.state.value)

    val id = ticking.book(booking(), "ada").getOrThrow()

    val member = ticking.state.value.members.single()
    assertEquals("ada", member.uid)
    assertTrue(member.createdParty(ticking.state.value.reservation(id)))
  }

  @Test
  fun aQuestThatIsntAnActiveOneOfTheVenueCantBeBooked() = runTest {
    val before = world.state.value

    listOf(booking("missing"), booking("draft"), booking("solo", venueId = "bar")).forEach {
      assertTrue(reservations.createReservation(it, "ada").isFailure)
    }
    assertEquals(before, world.state.value)
  }

  @Test
  fun eachBookingHasAPartyCodeThatFindsIt() = runTest {
    val ids = List(40) { book(uid = "explorer-$it") }
    val codes = ids.map { stored(it).partyCode!! }

    assertTrue("$codes", codes.all(::isPartyCode) && codes.distinct().size == ids.size)
    ids.zip(codes).forEach { (id, code) ->
      val typed = " ${code.take(3)} ${code.drop(3)}".lowercase()
      assertEquals(Result.success(id), reservations.findReservationIdByCode(typed))
    }
  }

  @Test
  fun anUnknownCodeIsReportedAsStoredAndAnythingElseAsTyped() = runTest {
    mapOf("abc def" to "ABCDEF", "not a code" to "not a code").forEach { (typed, reported) ->
      val error = reservations.findReservationIdByCode(typed).exceptionOrNull()
      assertEquals(reported, (error as PartyCodeNotFoundException).code)
    }
  }

  @Test
  fun aPreviewCountsTheJoinedMembersOnly() = runTest {
    val id = book()
    world.joinParty(id, "bob").getOrThrow()
    world.joinParty(id, "eve").getOrThrow()
    world.leaveParty(id, "eve").getOrThrow()

    assertEquals(Result.success(PartyPreview(stored(id), 2)), reservations.getPartyPreview(id))
    val missing = reservations.getPartyPreview("missing").exceptionOrNull()
    assertTrue("$missing", missing is NoSuchElementException)
  }

  @Test
  fun theVenuesAnswerReachesTheExplorersAndTheVenuesLists() = runTest {
    val id = book()
    val pending = stored(id)
    val explorers = emissionsOf(reservations.observeForExplorer("ada"))
    val venues = emissionsOf(reservations.observeForVenue("cafe"))
    time = 9_000L

    world.approveBooking(id).getOrThrow()

    val approved = pending.copy(status = ReservationStatus.APPROVED, approvedAt = 9_000L)
    assertEquals(listOf(listOf(pending), listOf(approved)), explorers)
    assertEquals(listOf(listOf(pending), listOf(approved)), venues)
    assertEquals(emptyList<Any>(), emissionsOf(reservations.observeForVenue("bar")).single())
  }

  @Test
  fun anExplorersListFollowsThePartiesTheyJoinAndLeave() = runTest {
    val id = book()
    val seen = emissionsOf(reservations.observeForExplorer("bob"))

    world.joinParty(id, "bob").getOrThrow()
    world.leaveParty(id, "bob").getOrThrow()

    assertEquals(listOf(emptyList(), listOf(stored(id)), emptyList()), seen)
  }

  @Test
  fun onlyTheAllowedChangesOfStatusAreMade() = runTest {
    val declined = book().also { world.declineBooking(it).getOrThrow() }
    assertEquals(ReservationStatus.REJECTED, stored(declined).status)
    assertNull(stored(declined).approvedAt)

    val approved = book().also { world.approveBooking(it).getOrThrow() }
    reservations.updateStatus(approved, ReservationStatus.CANCELLED).getOrThrow()
    // Cancelling keeps when it was approved
    assertEquals(5_000L, stored(approved).approvedAt)

    listOf(world.approveBooking(declined), world.declineBooking(approved)).forEach {
      assertTrue("$it", it.exceptionOrNull() is IllegalStateException)
    }
    val missing = world.approveBooking("missing").exceptionOrNull()
    assertTrue("$missing", missing is NoSuchElementException)
  }

  @Test
  fun aPartyTooSmallForItsQuestCantBeApprovedYet() = runTest {
    val id = book("duo")

    val error = world.approveBooking(id).exceptionOrNull()
    assertTrue("$error", error is IllegalStateException)
    assertEquals(ReservationStatus.PENDING, stored(id).status)

    world.joinParty(id, "bob").getOrThrow()
    assertEquals(Result.success(Unit), world.approveBooking(id))
  }
}
