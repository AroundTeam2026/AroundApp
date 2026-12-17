// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_REJECT_REASON_LENGTH
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests a tutorial's proofs: what the party and the venue may do, and who sees it. */
class SandboxCompletionRepositoryTest {
  private var now = 5_000L
  private val booked = approvedBooking { now }
  private val world = booked.first
  private val id = booked.second
  private val completions = SandboxCompletionRepository(world)

  private suspend fun send(
      answer: String = "A latte",
      uid: String = "ada",
      venue: String = "venue",
  ) = completions.submit(id, venue, uid, Proof.Text(answer))

  private suspend fun stored() = completions.observeForReservation(id).first().single()

  @Test
  fun aSentProofWaitsForTheVenue() = runTest {
    assertEquals(WriteConfirmation.CONFIRMED, send().getOrThrow())

    val expected =
        Completion(
            id = id,
            reservationId = id,
            venueId = "venue",
            explorerUid = "ada",
            proof = Proof.Text("A latte"),
            status = CompletionStatus.PENDING,
            rejectReason = null,
            submittedAt = 5_000L,
        )
    assertEquals(expected, stored())
  }

  @Test
  fun theVenuesAnswersReachWhoeverWatchesTheProof() = runTest {
    val statuses = emissionsOf(completions.observeForReservation(id))

    send().getOrThrow()
    world.rejectProof(id, "Too blurry").getOrThrow()
    world.approveProof(id).getOrThrow()

    assertEquals(
        listOf(
            null,
            CompletionStatus.PENDING,
            CompletionStatus.REJECTED,
            CompletionStatus.APPROVED,
        ),
        statuses.map { it.singleOrNull()?.status },
    )
    assertEquals(
        listOf(null, null, "Too blurry", null),
        statuses.map { it.singleOrNull()?.rejectReason },
    )
  }

  @Test
  fun anyMemberCanReplaceARejectedProof() = runTest {
    send().getOrThrow()
    completions.reject(id, "Wrong drink").getOrThrow()
    now = 6_000L

    send("A pumpkin latte", uid = "bob").getOrThrow()

    val sent = stored()
    assertEquals(CompletionStatus.PENDING, sent.status)
    assertEquals(null, sent.rejectReason)
    assertEquals("bob", sent.explorerUid)
    assertEquals(Proof.Text("A pumpkin latte"), sent.proof)
    assertEquals(6_000L, sent.submittedAt)
  }

  @Test
  fun anApprovedProofIsFinal() = runTest {
    send().getOrThrow()
    completions.approve(id).getOrThrow()

    assertRefused(send("Another"))
    assertRefused(completions.approve(id))
    assertRefused(completions.reject(id, "No"))
    assertEquals(Proof.Text("A latte"), stored().proof)
  }

  @Test
  fun aProofIsOnlyTakenFromThePartyOfAnApprovedBooking() = runTest {
    assertRefused(send(uid = "eve"))
    assertRefused(send(venue = "other"))
    assertRefused(completions.submit(id, "venue", "ada", Proof.Photo("gs://sandbox/1")))

    val pending = world.book(adasBooking(), "ada").getOrThrow()
    assertRefused(completions.submit(pending, "venue", "ada", Proof.Text("Early")))
    world.leaveParty(id, "bob").getOrThrow()
    assertRefused(send(uid = "bob"))

    val missing = completions.submit("missing", "venue", "ada", Proof.Text("?")).exceptionOrNull()
    assertTrue("$missing", missing is NoSuchElementException)
    assertTrue(world.state.value.completions.isEmpty())
  }

  @Test
  fun aRejectionNeedsAReasonThatFitsAndAProof() = runTest {
    send().getOrThrow()

    for (reason in listOf(" ", "a".repeat(MAX_REJECT_REASON_LENGTH + 1))) {
      val error = completions.reject(id, reason).exceptionOrNull()
      assertTrue("$error", error is IllegalArgumentException)
    }
    for (answer in listOf(completions.approve("missing"), completions.reject("missing", "No"))) {
      assertTrue("$answer", answer.exceptionOrNull() is NoSuchElementException)
    }
    assertEquals(CompletionStatus.PENDING, stored().status)
    completions.reject(id, "a".repeat(MAX_REJECT_REASON_LENGTH)).getOrThrow()
  }

  // As in firestore.rules: the venue could otherwise answer a proof nobody is there for
  @Test
  fun onceAProofIsSentNobodyLeavesOrCancels() = runTest {
    send().getOrThrow()
    completions.reject(id, "Too blurry").getOrThrow()

    assertRefused(world.leaveParty(id, "bob"))
    assertRefused(world.changeBooking(id, ReservationStatus.CANCELLED))
    assertEquals(2, world.state.value.joinedCount(id))
  }

  @Test
  fun withoutAProofTheCreatorCanStillCancel() = runTest {
    world.changeBooking(id, ReservationStatus.CANCELLED).getOrThrow()

    assertRefused(send())
  }

  @Test
  fun aVenueAndABookingSeeOnlyTheirOwnProofs() = runTest {
    send().getOrThrow()
    val second = world.book(adasBooking(), "ada").getOrThrow()
    world.approveBooking(second).getOrThrow()
    completions.submit(second, "venue", "ada", Proof.Text("Again")).getOrThrow()

    suspend fun ofVenue(venueId: String) =
        completions.observeForVenue(venueId).first().map { it.reservationId }
    assertEquals(listOf(id, second), ofVenue("venue"))
    assertEquals(emptyList<String>(), ofVenue("other"))
    assertEquals(listOf(second), completions.observeForReservation(second).first().map { it.id })
  }
}
