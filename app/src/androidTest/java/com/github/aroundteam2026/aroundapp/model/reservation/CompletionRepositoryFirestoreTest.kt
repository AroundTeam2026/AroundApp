// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith

/**
 * Tests [CompletionRepositoryFirestore] on the Auth and Firestore emulators, started with `firebase
 * emulators:start --only auth,firestore --project demo-project`, so firestore.rules apply.
 *
 * Two clients take part, each from [emulatorClient] on its own named [FirebaseApp] on the
 * `demo-project` id, never the default app, so the tests cannot reach the real project: the
 * explorer submits completions and the venue answers them. Each client has its own cache, so what
 * the venue reads has been accepted by the server. Each test signs in fresh users and has them make
 * an approved reservation of a new quest, as the rules require, so tests never see each other's
 * completions. Each test's KDoc names the production bug it catches.
 */
@RunWith(AndroidJUnit4::class)
class CompletionRepositoryFirestoreTest {
  /**
   * Fails any test, including its setUp, that runs longer than this instead of blocking CI forever.
   * It is longer than the setUp and test body timeouts added together, so one of those reports
   * where the test was stuck before this rule cuts it off.
   */
  @get:Rule val timeout: Timeout = Timeout.millis(RULE_TIMEOUT_MS)

  /** The signed-in explorer's client, from [setUp]. */
  private lateinit var explorerDb: FirebaseFirestore

  /** The signed-in venue's client, from [setUp]. */
  private lateinit var venueDb: FirebaseFirestore

  /** Repository used by the signed-in explorer, who submits every completion. */
  private lateinit var explorerRepository: CompletionRepositoryFirestore

  /** Repository used by the signed-in venue, which answers the completions. */
  private lateinit var venueRepository: CompletionRepositoryFirestore

  /** Uid of the explorer signed in by [setUp]. */
  private lateinit var explorerUid: String

  /** Uid of the second explorer signed in by [approvedReservationWithFriend]. */
  private lateinit var friendUid: String

  /** Uid of the venue signed in by [setUp], used as the venue id of every reservation. */
  private lateinit var venueId: String

  /** Signs in a fresh explorer and a fresh venue, each on their own client of the emulator. */
  @Before
  fun setUp() =
      runBlocking<Unit> {
        withTimeout(SETUP_TIMEOUT_MS) {
          explorerUid = signInNewUser(EXPLORER_APP, Role.EXPLORER)
          venueId = signInNewUser(VENUE_APP, Role.VENUE)
          explorerDb = emulatorClient(EXPLORER_APP)
          venueDb = emulatorClient(VENUE_APP)
        }
        explorerRepository = CompletionRepositoryFirestore(explorerDb)
        venueRepository = CompletionRepositoryFirestore(venueDb)
      }

  /**
   * Bug: a field is dropped or mis-mapped on write or read (e.g. venueId and explorerUid swapped,
   * submittedAt not the server's time, the id not taken from the document id).
   */
  @Test
  fun submit_thenObserveForVenue_roundTripsEveryField() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val before = System.currentTimeMillis()

    val id = submit(reservationId)

    val fetched = fetchAsVenue(id)
    // The server's time (#755): the emulator runs on this machine, so it is close to the clock
    assertTrue(
        fetched.submittedAt in before - CLOCK_SKEW_MS..System.currentTimeMillis() + CLOCK_SKEW_MS
    )
    assertEquals(
        Completion(
            id = completionId(reservationId),
            reservationId = reservationId,
            venueId = venueId,
            explorerUid = explorerUid,
            proof = TEXT_PROOF,
            status = CompletionStatus.PENDING,
            rejectReason = null,
            submittedAt = fetched.submittedAt,
        ),
        fetched,
    )
  }

  /** Bug: a photo is stored or read back as a text answer, or the rules refuse a photo proof. */
  @Test
  fun submit_ofAPhotoProof_roundTripsTheProof() = withTimeoutBlocking {
    val id = submit(approvedReservation(ProofType.PHOTO), PHOTO_PROOF)

    assertEquals(PHOTO_PROOF, fetchAsVenue(id).proof)
  }

  /** Bug: a time is stored as a number, or an absent proof or reason as null (the rules refuse). */
  @Test
  fun submit_storesSchemaTypes() = withTimeoutBlocking {
    val stored = stored(submit(approvedReservation()))

    assertTrue(stored["submittedAt"] is Timestamp)
    assertEquals("PENDING", stored["status"])
    assertFalse(stored.contains("photoUrl"))
    assertFalse(stored.contains("rejectReason"))
  }

  @Test
  fun submit_storesTheProofIdItIsGiven() = withTimeoutBlocking {
    val reservationId = approvedReservation()

    explorerRepository
        .submit(reservationId, venueId, explorerUid, TEXT_PROOF, "kept-upload")
        .getOrThrow()

    assertEquals("kept-upload", stored(completionId(reservationId))["proofId"])
  }

  @Test
  fun submit_withoutAProofId_givesEachProofANewOne() = withTimeoutBlocking {
    val reservationId = approvedReservation()

    submit(reservationId)
    val first = stored(completionId(reservationId))["proofId"]
    submit(reservationId)
    val second = stored(completionId(reservationId))["proofId"]

    assertTrue("$first is not a filled id", first is String && first.isNotBlank())
    assertNotEquals(first, second)
  }

  /** Bug: submit returns before the server has the completion, so a success proves nothing. */
  @Test
  fun submit_returnsOnceTheServerHasTheCompletion() = withTimeoutBlocking {
    val id = submit(approvedReservation())

    // No waitForPendingWrites: the server must already have it
    assertTrue(stored(id).exists())
  }

  /**
   * Bug: a new proof is refused, or is stored next to the first, or keeps a rejection's reason, so
   * the venue reviews the old proof or sees it as rejected.
   */
  @Test
  fun submit_overAPendingAndARejectedCompletion_replacesItWithANewPendingOne() =
      withTimeoutBlocking {
        val reservationId = approvedReservation()
        val id = submit(reservationId)

        explorerRepository
            .submit(reservationId, venueId, explorerUid, Proof.Text("While pending"))
            .getOrThrow()
        assertEquals(Proof.Text("While pending"), fetchAsVenue(id).proof)

        venueRepository.reject(id, REASON).getOrThrow()
        explorerRepository
            .submit(reservationId, venueId, explorerUid, Proof.Text("After the rejection"))
            .getOrThrow()

        val resent = fetchAsVenue(id)
        assertEquals(Proof.Text("After the rejection"), resent.proof)
        assertEquals(CompletionStatus.PENDING, resent.status)
        assertNull(resent.rejectReason)
        assertEquals(1, venueRepository.observeForVenue(venueId).first().size)
      }

  /**
   * Bug: a new proof replaces an approved one, or comes back as a plain refusal that the ViewModel
   * can't tell from any other. It must fail with [IllegalStateException] and keep the approved one.
   */
  @Test
  fun submit_overAnApprovedCompletion_failsWithIllegalStateAndKeepsIt() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val id = submit(reservationId)
    venueRepository.approve(id).getOrThrow()

    val result =
        explorerRepository.submit(reservationId, venueId, explorerUid, Proof.Text("Another answer"))

    assertTrue(result.exceptionOrNull() is IllegalStateException)
    assertEquals(TEXT_PROOF.answer, stored(id).getString("textAnswer"))
    assertEquals("APPROVED", stored(id).getString("status"))
  }

  /** Bug: another explorer's submission goes through, or isn't reported as the refusal it is. */
  @Test
  fun submit_forAnotherExplorerThanTheSignedInUser_returnsPermissionDenied() = withTimeoutBlocking {
    val reservationId = approvedReservation()

    assertPermissionDenied(
        explorerRepository.submit(reservationId, venueId, FRIEND_UID, TEXT_PROOF)
    )
  }

  /**
   * Bug: any refusal over a stored completion is reported as "can no longer be replaced", when only
   * an approved one can't be. A pending one refused for another reason is a plain refusal.
   */
  @Test
  fun submit_overAPendingCompletionRefusedForAnotherReason_returnsPermissionDenied() =
      withTimeoutBlocking {
        val reservationId = pendingReservation()
        writeBypassingRules(
            "$COMPLETIONS/${completionId(reservationId)}",
            validFields() + ("reservationId" to reservationId),
        )

        assertPermissionDenied(
            explorerRepository.submit(reservationId, venueId, explorerUid, TEXT_PROOF)
        )
      }

  /**
   * Bug: the read that follows a refusal lets its own refusal escape, or reports another party's
   * completion as this explorer's second submission, when they may not read it.
   */
  @Test
  fun submit_overACompletionTheCallerCannotRead_returnsPermissionDenied() = withTimeoutBlocking {
    val reservationId = newId()
    writeBypassingRules(
        "$COMPLETIONS/${completionId(reservationId)}",
        validFields() + ("reservationId" to reservationId) + ("explorerUid" to FRIEND_UID),
    )

    assertPermissionDenied(
        explorerRepository.submit(reservationId, venueId, explorerUid, TEXT_PROOF)
    )
  }

  /**
   * Bug: a member who didn't book can't send the party's proof, or it is stored under their uid
   * instead of the reservation, so the rest of the party doesn't find it.
   */
  @Test
  fun submit_byAnotherJoinedMember_isThePartysCompletion() = withTimeoutBlocking {
    val reservationId = approvedReservationWithFriend()

    val confirmation =
        friendRepository().submit(reservationId, venueId, friendUid, TEXT_PROOF).getOrThrow()

    val id = completionId(reservationId)
    val partys = explorerRepository.observeForReservation(reservationId).first { it.isNotEmpty() }
    assertEquals(WriteConfirmation.CONFIRMED, confirmation)
    assertEquals(listOf(id to friendUid), partys.map { it.id to it.explorerUid })
  }

  /**
   * Bug: a member can't fix a teammate's proof, or the new proof keeps the teammate's uid, so the
   * party's completion names the wrong sender.
   */
  @Test
  fun submit_byAnotherMemberOverThePartysProof_replacesItAsTheirs() = withTimeoutBlocking {
    val reservationId = approvedReservationWithFriend()
    val id = submit(reservationId)

    friendRepository()
        .submit(reservationId, venueId, friendUid, Proof.Text("Another answer"))
        .getOrThrow()

    assertEquals(friendUid, stored(id).getString("explorerUid"))
    assertEquals("Another answer", stored(id).getString("textAnswer"))
  }

  /** Bug: a completion of a reservation the venue hasn't approved is reported as stored. */
  @Test
  fun submit_forAReservationNotApproved_returnsPermissionDenied() = withTimeoutBlocking {
    val reservationId = pendingReservation()

    assertPermissionDenied(
        explorerRepository.submit(reservationId, venueId, explorerUid, TEXT_PROOF)
    )
    assertFalse(stored(completionId(reservationId)).exists())
  }

  /**
   * Bug: submit waits for the server without a limit, so it hangs while the device is offline, or
   * fails instead of leaving the write queued until the device is back online.
   */
  @Test
  fun submit_whileOffline_isQueuedAfterTheTimeoutAndSentOnceBackOnline() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val repository = CompletionRepositoryFirestore(explorerDb, confirmTimeoutMs = SHORT_TIMEOUT_MS)
    explorerDb.disableNetwork().await()
    val confirmation: WriteConfirmation
    try {
      confirmation = repository.submit(reservationId, venueId, explorerUid, TEXT_PROOF).getOrThrow()
    } finally {
      explorerDb.enableNetwork().await()
    }
    explorerDb.waitForPendingWrites().await()

    assertEquals(WriteConfirmation.QUEUED, confirmation)
    val id = completionId(reservationId)
    assertEquals(id, fetchAsVenue(id).id)
  }

  /**
   * Bug: the completion's listener leaves out metadata changes, or pendingWrite isn't read from
   * them, so a proof queued offline never shows as waiting to send, or still does once the server
   * has it.
   */
  @Test
  fun observeForReservation_ofAProofSubmittedOffline_isPendingUntilTheServerHasIt() =
      withTimeoutBlocking {
        val reservationId = approvedReservation()
        val repository =
            CompletionRepositoryFirestore(explorerDb, confirmTimeoutMs = SHORT_TIMEOUT_MS)
        val emissions = Channel<List<Completion>>(Channel.UNLIMITED)
        val collector =
            launch(start = CoroutineStart.UNDISPATCHED) {
              repository.observeForReservation(reservationId).collect(emissions::send)
            }
        try {
          explorerDb.disableNetwork().await()
          try {
            repository.submit(reservationId, venueId, explorerUid, TEXT_PROOF).getOrThrow()
            do {
              val latest = emissions.receive()
            } while (latest.none { it.pendingWrite })
          } finally {
            explorerDb.enableNetwork().await()
          }

          // The confirmation only changes the metadata, so without it this fails on the timeout
          do {
            val latest = emissions.receive()
          } while (latest.none { !it.pendingWrite })
        } finally {
          collector.cancel()
        }
      }

  /**
   * Bug: the completion's listener passes on metadata changes that leave it equal, so a
   * disconnection emits the same proof again and whatever collects it starts over.
   */
  @Test
  fun observeForReservation_afterAReconnection_emitsOnlyWhenTheProofChanges() =
      withTimeoutBlocking {
        val reservationId = approvedReservation()
        val id = submit(reservationId)
        val emissions = Channel<List<Completion>>(Channel.UNLIMITED)
        val collector =
            launch(start = CoroutineStart.UNDISPATCHED) {
              explorerRepository.observeForReservation(reservationId).collect(emissions::send)
            }
        try {
          do {
            val latest = emissions.receive()
          } while (latest.none { !it.pendingWrite })

          explorerDb.disableNetwork().await()
          explorerDb.enableNetwork().await()
          venueRepository.approve(id).getOrThrow()

          // A copy emitted for the network change would come before the answer
          assertEquals(CompletionStatus.APPROVED, emissions.receive().single().status)
        } finally {
          collector.cancel()
        }
      }

  /** Bug: an exception escapes submit instead of becoming a failure. */
  @Test
  fun submit_returnsFailureWhenTheClientIsTerminated() = withTimeoutBlocking {
    val terminated = emulatorClient(TERMINATED_APP)
    terminated.terminate().await()

    val result =
        CompletionRepositoryFirestore(terminated).submit("r", venueId, explorerUid, TEXT_PROOF)

    assertTrue(result.isFailure)
  }

  /** Bug: observeForVenue does not filter on the venue, or also filters on the status. */
  @Test
  fun observeForVenue_returnsEveryCompletionOfThatVenueWhateverItsStatus() = withTimeoutBlocking {
    val answered = submit(approvedReservation())
    venueRepository.reject(answered, REASON).getOrThrow()
    val pending = submit(approvedReservation())

    val ids =
        venueRepository
            .observeForVenue(venueId)
            .first { list ->
              list.any { it.id == answered && it.status == CompletionStatus.REJECTED } &&
                  list.any { it.id == pending }
            }
            .map { it.id }

    assertEquals(setOf(answered, pending), ids.toSet())
  }

  /** Bug: observeForReservation misses the party's completion, or leaks another party's. */
  @Test
  fun observeForReservation_returnsThePartysCompletionOnly() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val partyProof = submit(reservationId)
    submit(approvedReservation())

    val ids = explorerRepository.observeForReservation(reservationId).first().map { it.id }

    assertEquals(listOf(partyProof), ids)
  }

  /** Bug: the flow reads once (get()) instead of listening, so later completions never arrive. */
  @Test
  fun observeForVenue_emitsACompletionSubmittedAfterSubscribing() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val emissions = Channel<List<Completion>>(Channel.UNLIMITED)
    val collector =
        launch(start = CoroutineStart.UNDISPATCHED) {
          venueRepository.observeForVenue(venueId).collect(emissions::send)
        }
    try {
      // The first emission proves the listener is attached before the write.
      emissions.receive()

      val id = submit(reservationId)

      // No assertion needed: a one-shot flow never emits again, so this loop never ends and the
      // test fails on TIMEOUT_MS.
      do {
        val latest = emissions.receive()
      } while (latest.none { it.id == id })
    } finally {
      collector.cancel()
    }
  }

  /** Bug: the party's flow misses the venue's answer, so the overview keeps showing pending. */
  @Test
  fun observeForReservation_followsTheVenuesAnswer() = withTimeoutBlocking {
    val reservationId = approvedReservation()
    val id = submit(reservationId)
    val emissions = Channel<List<Completion>>(Channel.UNLIMITED)
    val collector =
        launch(start = CoroutineStart.UNDISPATCHED) {
          explorerRepository.observeForReservation(reservationId).collect(emissions::send)
        }
    try {
      // The first emission proves the listener is attached before the write.
      emissions.receive()

      venueRepository.reject(id, REASON).getOrThrow()

      // No assertion needed: without the answer this loop never ends and the test fails on
      // TIMEOUT_MS.
      do {
        val latest = emissions.receive()
      } while (latest.none { it.id == id && it.rejectReason == REASON })
    } finally {
      collector.cancel()
    }
  }

  /** Bug: a malformed completion crashes the listener or ends the flow instead of being skipped. */
  @Test
  fun observe_skipsMalformedDocuments() = withTimeoutBlocking {
    val malformed =
        mapOf(
            "no proof" to validFields() - "textAnswer",
            "two proofs" to validFields() + ("photoUrl" to PHOTO_PROOF.location),
            "no submittedAt" to validFields() - "submittedAt",
            "an unknown status" to validFields() + ("status" to "LOST"),
            "a reason while pending" to validFields() + ("rejectReason" to REASON),
        )
    malformed.values.forEach { writeBypassingRules("$COMPLETIONS/${newId()}", it) }
    val validId = submit(approvedReservation())

    val forVenue =
        venueRepository.observeForVenue(venueId).first { list -> list.any { it.id == validId } }

    assertEquals(listOf(validId), forVenue.map { it.id })
  }

  /** Bug: approve writes more than the status (the rules refuse that), or the wrong status. */
  @Test
  fun approve_byTheVenue_changesOnlyTheStatus() = withTimeoutBlocking {
    val id = submit(approvedReservation())
    val before = fetchAsVenue(id)

    venueRepository.approve(id).getOrThrow()

    val after = fetchAsVenue(id) { it.status == CompletionStatus.APPROVED }
    assertEquals(before.copy(status = CompletionStatus.APPROVED), after)
  }

  /** Bug: reject loses the reason, or changes more than the status and the reason. */
  @Test
  fun reject_byTheVenue_changesOnlyTheStatusAndTheReason() = withTimeoutBlocking {
    val id = submit(approvedReservation())
    val before = fetchAsVenue(id)

    venueRepository.reject(id, REASON).getOrThrow()

    val after = fetchAsVenue(id) { it.status == CompletionStatus.REJECTED }
    assertEquals(before.copy(status = CompletionStatus.REJECTED, rejectReason = REASON), after)
  }

  /** Bug: the rejection's reason stays on the document, which the rules and [Completion] refuse. */
  @Test
  fun approve_aRejectedCompletion_removesTheReason() = withTimeoutBlocking {
    val id = submit(approvedReservation())
    val before = fetchAsVenue(id)
    venueRepository.reject(id, REASON).getOrThrow()

    venueRepository.approve(id).getOrThrow()

    val after = fetchAsVenue(id) { it.status == CompletionStatus.APPROVED }
    assertEquals(before.copy(status = CompletionStatus.APPROVED), after)
    assertFalse(stored(id).contains("rejectReason"))
  }

  /** Bug: a blank reason reaches the transaction, where [Completion] or the rules would refuse. */
  @Test
  fun reject_withABlankReason_failsAndChangesNothing() = withTimeoutBlocking {
    val id = submit(approvedReservation())

    val result = venueRepository.reject(id, " ")

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertEquals("PENDING", stored(id).getString("status"))
  }

  @Test
  fun rejectAccepts300CharactersButRefuses301WithoutChangingTheProof() = withTimeoutBlocking {
    val id = submit(approvedReservation())
    val before = stored(id).data

    assertTrue(
        venueRepository.reject(id, "x".repeat(MAX_REJECT_REASON_LENGTH + 1)).exceptionOrNull()
            is IllegalArgumentException
    )
    assertEquals(before, stored(id).data)

    val reason = "x".repeat(MAX_REJECT_REASON_LENGTH)
    venueRepository.reject(id, reason).getOrThrow()
    assertEquals(reason, fetchAsVenue(id) { it.status == CompletionStatus.REJECTED }.rejectReason)
  }

  /**
   * Bug: an answer does not check canTransition, so a final status can change, or the refusal comes
   * back with the wrong exception. Both answers go through it on the stored status.
   */
  @Test
  fun answer_toAnAnsweredCompletion_failsWithIllegalStateAndKeepsTheAnswer() = withTimeoutBlocking {
    val id = submit(approvedReservation())
    venueRepository.approve(id).getOrThrow()

    val rejected = venueRepository.reject(id, REASON)
    val approved = venueRepository.approve(id)

    assertTrue(rejected.exceptionOrNull() is IllegalStateException)
    assertTrue(approved.exceptionOrNull() is IllegalStateException)
    assertEquals("APPROVED", stored(id).getString("status"))
    assertFalse(stored(id).contains("rejectReason"))
  }

  /**
   * Bug: an answer throws, hangs or writes for an id with no document instead of returning a
   * failure. The rules let anyone signed in find that an id has no completion, so the transaction
   * sees it missing.
   */
  @Test
  fun answer_forAnUnknownId_failsWithNoSuchElement() = withTimeoutBlocking {
    assertTrue(venueRepository.approve("unknown").exceptionOrNull() is NoSuchElementException)
    assertTrue(
        venueRepository.reject("unknown", REASON).exceptionOrNull() is NoSuchElementException
    )
  }

  /** Bug: an answer changes a document that cannot be mapped to a Completion. */
  @Test
  fun answer_forAMalformedDocument_failsWithNoSuchElement() = withTimeoutBlocking {
    val id = newId()
    writeBypassingRules("$COMPLETIONS/$id", validFields() - "textAnswer")

    val result = venueRepository.approve(id)

    assertTrue(result.exceptionOrNull() is NoSuchElementException)
    assertEquals("PENDING", stored(id).getString("status"))
  }

  /** Bug: the explorer's answer goes through, or isn't reported as the refusal it is. */
  @Test
  fun answer_byTheExplorer_returnsPermissionDeniedAndChangesNothing() = withTimeoutBlocking {
    val id = submit(approvedReservation())

    assertPermissionDenied(explorerRepository.approve(id))
    assertEquals("PENDING", stored(id).getString("status"))
  }

  /** A fresh document id, so documents written past the rules never meet those of another run. */
  private fun newId(): String = explorerDb.collection(COMPLETIONS).document().id

  /** The fields of a valid pending completion of the explorer, for [writeBypassingRules]. */
  private fun validFields(): Map<String, Any> =
      mapOf(
          "reservationId" to "r",
          "venueId" to venueId,
          "explorerUid" to explorerUid,
          "textAnswer" to TEXT_PROOF.answer,
          "status" to "PENDING",
          "submittedAt" to Timestamp.now(),
      )

  /**
   * Has the venue create an active quest asking for [proofType], and the explorer reserve it.
   *
   * @return the pending reservation's id.
   */
  private suspend fun pendingReservation(proofType: ProofType = ProofType.TEXT): String {
    val quest =
        Quest(
            id = "",
            venueId = venueId,
            radiusMeters = 50,
            title = "Title",
            description = "Description",
            requirements = "Requirements",
            proofType = proofType,
            reward = null,
            status = QuestStatus.ACTIVE,
            createdAt = 0L,
            updatedAt = 0L,
        )
    val questId = QuestRepositoryFirestore(venueDb).createQuest(quest).getOrThrow()
    venueDb.waitForPendingWrites().await()
    return ReservationRepositoryFirestore(explorerDb)
        .createReservation(
            Reservation(
                id = "",
                questId = questId,
                venueId = venueId,
                slotStart = SLOT_START,
                status = ReservationStatus.PENDING,
                createdAt = 0L,
                explorerName = EXPLORER_NAME,
            ),
            explorerUid,
        )
        .getOrThrow()
  }

  /** Same as [pendingReservation], with the venue approving it. */
  private suspend fun approvedReservation(proofType: ProofType = ProofType.TEXT): String {
    val id = pendingReservation(proofType)
    ReservationRepositoryFirestore(venueDb)
        .updateStatus(id, ReservationStatus.APPROVED)
        .getOrThrow()
    return id
  }

  /**
   * Same as [approvedReservation], with a second explorer, signed in as [friendUid] on
   * [FRIEND_APP], joining the party before the venue approves it.
   */
  private suspend fun approvedReservationWithFriend(): String {
    friendUid = signInNewUser(FRIEND_APP, Role.EXPLORER)
    val id = pendingReservation()
    PartyRepositoryFirestore(emulatorClient(FRIEND_APP)).join(id, friendUid).getOrThrow()
    ReservationRepositoryFirestore(venueDb)
        .updateStatus(id, ReservationStatus.APPROVED)
        .getOrThrow()
    return id
  }

  /** Repository used by the second explorer of [approvedReservationWithFriend]. */
  private fun friendRepository() = CompletionRepositoryFirestore(emulatorClient(FRIEND_APP))

  /** Submits [proof] as the explorer and returns the completion's id. */
  private suspend fun submit(reservationId: String, proof: Proof = TEXT_PROOF): String =
      explorerRepository.submit(reservationId, venueId, explorerUid, proof).getOrThrow().let {
        completionId(reservationId)
      }

  /**
   * Reads the completion with [id] through the venue's client, once [until] accepts it. The
   * listener may first deliver an older snapshot, hence [until] for checks after an answer.
   */
  private suspend fun fetchAsVenue(
      id: String,
      until: (Completion) -> Boolean = { true },
  ): Completion =
      venueRepository
          .observeForVenue(venueId)
          .first { list -> list.any { it.id == id && until(it) } }
          .first { it.id == id }

  /** The document stored on the server for [id], read as the venue so the rules allow it. */
  private suspend fun stored(id: String): DocumentSnapshot =
      venueDb.collection(COMPLETIONS).document(id).get(Source.SERVER).await()

  /** Asserts [result] is a failure caused by the security rules refusing the write. */
  private fun assertPermissionDenied(result: Result<*>) {
    val error = result.exceptionOrNull()
    assertTrue("Expected a Firestore exception but got $error", error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as FirebaseFirestoreException).code,
    )
  }

  private companion object {
    /** Name of the Firestore collection under test. */
    const val COMPLETIONS = "completions"

    /** Name of the app the explorer signs in on. */
    const val EXPLORER_APP = "completion-test-explorer"

    /** Name of the app the venue signs in on. */
    const val VENUE_APP = "completion-test-venue"

    /** Name of the app a second member of the explorer's party signs in on. */
    const val FRIEND_APP = "completion-test-friend"

    /** Name of the app whose client is terminated on purpose. */
    const val TERMINATED_APP = "completion-test-terminated"

    /** The display name [signInNewUser] saves, which a reservation must carry. */
    const val EXPLORER_NAME = "Test"

    /** Uid of an explorer who isn't signed in. */
    const val FRIEND_UID = "friend-uid"

    /** Why the tests' venue rejects a proof. */
    const val REASON = "Blurry photo"

    /** Longer than the setUp and test body timeouts added together. */
    const val RULE_TIMEOUT_MS = SETUP_TIMEOUT_MS + TIMEOUT_MS + 5_000L

    /** Short wait for a server that can't answer, as the device is offline. */
    const val SHORT_TIMEOUT_MS = 500L

    /** How far the emulator's clock may be from the test's: the same machine, so little. */
    const val CLOCK_SKEW_MS = 60_000L

    /** A slot far in the future, so the rules accept it whenever the tests run. */
    const val SLOT_START = 1_800_000_000_456L

    /** The proof of a `TEXT` quest. */
    val TEXT_PROOF = Proof.Text("The answer")

    /** The proof of a `PHOTO` quest. */
    val PHOTO_PROOF = Proof.Photo("https://example.test/proof.jpg")
  }
}
