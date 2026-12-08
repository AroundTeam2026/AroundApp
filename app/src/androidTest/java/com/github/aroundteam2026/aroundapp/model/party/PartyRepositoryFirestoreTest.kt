// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith

/**
 * Tests [PartyRepositoryFirestore] on the Auth and Firestore emulators, so firestore.rules apply.
 *
 * Three users take part, each on their own client from [emulatorClient]: the explorer who made the
 * reservation, and so is its first member, a friend who joins it, and the venue that owns it. Each
 * test signs in fresh users and has the explorer reserve a fresh active quest of the venue, so
 * tests never see each other's memberships. Each test's KDoc names the production bug it catches.
 */
@RunWith(AndroidJUnit4::class)
class PartyRepositoryFirestoreTest {
  /** Fails a stuck test, including its setUp, instead of blocking CI forever. */
  @get:Rule val timeout: Timeout = Timeout.millis(RULE_TIMEOUT_MS)

  private lateinit var explorerDb: FirebaseFirestore
  private lateinit var friendDb: FirebaseFirestore
  private lateinit var venueDb: FirebaseFirestore

  /** Each user's repository; the explorer's and the friend's join and withdraw at [JOINED_AT]. */
  private lateinit var explorer: PartyRepositoryFirestore
  private lateinit var friend: PartyRepositoryFirestore
  private lateinit var venue: PartyRepositoryFirestore

  private lateinit var explorerUid: String
  private lateinit var friendUid: String
  private lateinit var venueId: String

  /** The explorer's pending reservation, created by [setUp], with only their membership. */
  private lateinit var reservationId: String

  @Before
  fun setUp() =
      runBlocking<Unit> {
        withTimeout(SETUP_TIMEOUT_MS) {
          explorerUid = signInNewUser(EXPLORER_APP, Role.EXPLORER)
          friendUid = signInNewUser(FRIEND_APP, Role.EXPLORER)
          venueId = signInNewUser(VENUE_APP, Role.VENUE)
          explorerDb = emulatorClient(EXPLORER_APP)
          friendDb = emulatorClient(FRIEND_APP)
          venueDb = emulatorClient(VENUE_APP)
          reservationId = createPendingReservation(createActiveQuest())
        }
        explorer = PartyRepositoryFirestore(explorerDb) { JOINED_AT }
        friend = PartyRepositoryFirestore(friendDb) { JOINED_AT }
        venue = PartyRepositoryFirestore(venueDb)
      }

  /**
   * Bug: a field is dropped or mis-mapped, the document is not under `{reservationId}_{uid}`, which
   * the rules look memberships up by, or the times are not stored as timestamps.
   */
  @Test
  fun join_storesAJoinedMembershipUnderTheComposedId() = withTimeoutBlocking {
    assertEquals(WriteConfirmation.CONFIRMED, friend.join(reservationId, friendUid).getOrThrow())

    val document =
        friendDb
            .collection(PARTY_USER)
            .document("${reservationId}_$friendUid")
            .get(Source.SERVER)
            .await()
    assertTrue(document.get("joinedAt") is Timestamp)
    assertTrue(document.get("updatedAt") is Timestamp)
    assertEquals(
        PartyMember(reservationId, friendUid, PartyMemberStatus.JOINED, JOINED_AT, JOINED_AT),
        venue
            .observeMembers(reservationId)
            .first { members -> members.any { it.uid == friendUid } }
            .single { it.uid == friendUid },
    )
  }

  /** Bug: joining twice is reported as a success, or resets the first join's time. */
  @Test
  fun join_twice_returnsPermissionDeniedAndKeepsTheFirstJoin() = withTimeoutBlocking {
    friend.join(reservationId, friendUid).getOrThrow()

    val later = PartyRepositoryFirestore(friendDb) { WITHDRAWN_AT }
    assertPermissionDenied(later.join(reservationId, friendUid))
    val members =
        venue.observeMembers(reservationId).first { list -> list.any { it.uid == friendUid } }
    assertEquals(JOINED_AT, members.single { it.uid == friendUid }.joinedAt)
  }

  /** Bug: an explorer joins a party the venue has already answered. */
  @Test
  fun join_aReservationThatIsNoLongerPending_returnsPermissionDenied() = withTimeoutBlocking {
    ReservationRepositoryFirestore(venueDb)
        .updateStatus(reservationId, ReservationStatus.APPROVED)
        .getOrThrow()

    assertPermissionDenied(friend.join(reservationId, friendUid))
  }

  /**
   * Bug: joining or withdrawing doesn't move the reservation's joined count, so the rules refuse
   * the write, or the cap counts members who left.
   */
  @Test
  fun joinAndWithdraw_moveTheReservationsJoinedCount() = withTimeoutBlocking {
    assertEquals(1L, joinedCount())
    friend.join(reservationId, friendUid).getOrThrow()
    assertEquals(2L, joinedCount())
    // A later clock, or updatedAt doesn't change and the rules refuse the withdrawal
    PartyRepositoryFirestore(friendDb) { WITHDRAWN_AT }
        .withdraw(reservationId, friendUid)
        .getOrThrow()
    assertEquals(1L, joinedCount())
  }

  /** Bug: an explorer joins a party that already has the most members the rules allow. */
  @Test
  fun join_aFullParty_returnsPermissionDenied() = withTimeoutBlocking {
    // Filling the party for real takes MAX_PARTY_SIZE accounts; FirestoreRulesTest does that
    writeBypassingRules("$RESERVATIONS/$reservationId", mapOf("joinedCount" to MAX_PARTY_SIZE))

    assertPermissionDenied(friend.join(reservationId, friendUid))
  }

  /**
   * Bug: an explorer joins an exact-size party that already has as many members as its quest asks
   * for.
   */
  @Test
  fun join_aFullExactSizeParty_returnsPermissionDenied() = withTimeoutBlocking {
    // An exact party of one is full with its creator alone
    val full = createPendingReservation(createActiveQuest(exactPartySize = true))

    assertPermissionDenied(friend.join(full, friendUid))
  }

  /** Bug: the creator leaves their own party instead of cancelling the reservation. */
  @Test
  fun withdraw_byTheCreator_returnsPermissionDenied() = withTimeoutBlocking {
    // A later clock, so the rules refuse it for being the creator, not for an unchanged updatedAt
    val later = PartyRepositoryFirestore(explorerDb) { WITHDRAWN_AT }

    assertPermissionDenied(later.withdraw(reservationId, explorerUid))
  }

  /** Bug: a member leaves after sending their proof, which the venue would then review. */
  @Test
  fun withdraw_afterSendingTheProof_returnsPermissionDenied() = withTimeoutBlocking {
    val id = createPendingReservation(createActiveQuest(proofType = ProofType.TEXT))
    friend.join(id, friendUid).getOrThrow()
    ReservationRepositoryFirestore(venueDb)
        .updateStatus(id, ReservationStatus.APPROVED)
        .getOrThrow()
    CompletionRepositoryFirestore(friendDb)
        .submit(id, venueId, friendUid, Proof.Text(TEXT_ANSWER))
        .getOrThrow()
    friendDb.waitForPendingWrites().await()

    val later = PartyRepositoryFirestore(friendDb) { WITHDRAWN_AT }
    assertPermissionDenied(later.withdraw(id, friendUid))
  }

  /**
   * Bug: join waits for the server without a limit, so it hangs while the device is offline, fails
   * instead of leaving the write queued until the device is back online, or reports a write the
   * server hasn't answered as confirmed.
   */
  @Test
  fun join_whileOffline_isQueuedAfterTheTimeoutAndSentOnceBackOnline() = withTimeoutBlocking {
    val repository =
        PartyRepositoryFirestore(friendDb, confirmTimeoutMs = SHORT_TIMEOUT_MS) { JOINED_AT }
    friendDb.disableNetwork().await()
    try {
      assertEquals(WriteConfirmation.QUEUED, repository.join(reservationId, friendUid).getOrThrow())
    } finally {
      friendDb.enableNetwork().await()
    }
    friendDb.waitForPendingWrites().await()

    assertEquals(
        setOf(explorerUid, friendUid),
        venue
            .observeMembers(reservationId)
            .first { members -> members.any { it.uid == friendUid } }
            .map { it.uid }
            .toSet(),
    )
  }

  /**
   * Bug: observeMembership doesn't tell a join the server hasn't answered from one it accepted, so
   * the Join a party screen shows a queued join as joined, or never as joined (#909).
   */
  @Test
  fun observeMembership_ofAQueuedJoin_isPendingUntilTheServerAcceptsIt() = withTimeoutBlocking {
    val repository =
        PartyRepositoryFirestore(friendDb, confirmTimeoutMs = SHORT_TIMEOUT_MS) { JOINED_AT }
    friendDb.disableNetwork().await()
    try {
      repository.join(reservationId, friendUid).getOrThrow()
      assertEquals(true, friend.observeMembership(reservationId, friendUid).first()?.pendingWrite)
    } finally {
      friendDb.enableNetwork().await()
    }

    val accepted =
        friend.observeMembership(reservationId, friendUid).first { it == null || !it.pendingWrite }
    assertEquals(
        PartyMember(reservationId, friendUid, PartyMemberStatus.JOINED, JOINED_AT, JOINED_AT),
        accepted,
    )
  }

  /**
   * Bug: a queued join the server refuses, here as the venue approved the party meanwhile, still
   * shows as a membership, or the listener fails since the rules can't read a missing membership,
   * so the Join a party screen never tells the explorer (#909).
   */
  @Test
  fun observeMembership_ofAQueuedJoinTheServerRefuses_becomesNull() = withTimeoutBlocking {
    val repository =
        PartyRepositoryFirestore(friendDb, confirmTimeoutMs = SHORT_TIMEOUT_MS) { JOINED_AT }
    friendDb.disableNetwork().await()
    try {
      repository.join(reservationId, friendUid).getOrThrow()
      // Written here, so null later can only come from the server's refusal
      assertEquals(true, friend.observeMembership(reservationId, friendUid).first()?.pendingWrite)
      ReservationRepositoryFirestore(venueDb)
          .updateStatus(reservationId, ReservationStatus.APPROVED)
          .getOrThrow()
    } finally {
      friendDb.enableNetwork().await()
    }

    // Stops where the Join a party screen does, so a membership that briefly shows as accepted on
    // the way to its rollback fails this
    val answered =
        friend.observeMembership(reservationId, friendUid).first { it == null || !it.pendingWrite }
    assertEquals(null, answered)
  }

  /**
   * Bug: withdrawing deletes the membership, so the party's history is lost, does not record when
   * it happened, or can happen twice.
   */
  @Test
  fun withdraw_keepsTheMembershipRecordsWhenAndHappensOnce() = withTimeoutBlocking {
    friend.join(reservationId, friendUid).getOrThrow()

    PartyRepositoryFirestore(friendDb) { WITHDRAWN_AT }
        .withdraw(reservationId, friendUid)
        .getOrThrow()

    val members =
        venue.observeMembers(reservationId).first { list ->
          list.any { it.status == PartyMemberStatus.WITHDRAWN }
        }
    assertEquals(
        PartyMember(reservationId, friendUid, PartyMemberStatus.WITHDRAWN, JOINED_AT, WITHDRAWN_AT),
        members.single { it.uid == friendUid },
    )
    assertTrue(friend.withdraw(reservationId, friendUid).exceptionOrNull() is IllegalStateException)
  }

  /**
   * Bug: withdraw throws or hangs without a membership instead of returning a failure. The read
   * rule cannot evaluate a missing document, so the server answers PERMISSION_DENIED.
   */
  @Test
  fun withdraw_withoutAMembership_failsWithPermissionDenied() = withTimeoutBlocking {
    assertPermissionDenied(friend.withdraw(reservationId, friendUid))
  }

  /** Bug: withdraw changes a document that cannot be mapped to a PartyMember. */
  @Test
  fun withdraw_aMalformedMembership_failsWithNoSuchElement() = withTimeoutBlocking {
    // No status or times: the rules refuse it, so it goes past them. The friend has no membership
    // yet: the helper merges into an existing document, which would keep the explorer's fields.
    writeBypassingRules(
        "$PARTY_USER/${reservationId}_$friendUid",
        mapOf("reservationId" to reservationId, "uid" to friendUid),
    )

    assertTrue(
        friend.withdraw(reservationId, friendUid).exceptionOrNull() is NoSuchElementException
    )
  }

  /**
   * Bug: observeMembers reads once instead of listening, so a friend joining later never shows, or
   * the rules refuse a joined member's query of their party.
   */
  @Test
  fun observeMembers_byAMember_emitsAFriendJoiningAfterSubscribing() = withTimeoutBlocking {
    val emissions = Channel<List<PartyMember>>(Channel.UNLIMITED)
    val collector =
        launch(start = CoroutineStart.UNDISPATCHED) {
          explorer.observeMembers(reservationId).collect(emissions::send)
        }
    try {
      // The first emission proves the listener is attached before the friend joins
      emissions.receive()

      friend.join(reservationId, friendUid).getOrThrow()

      // A one-shot flow never emits again, so this loop fails the test on TIMEOUT_MS
      do {
        val latest = emissions.receive()
      } while (latest.none { it.uid == friendUid })
    } finally {
      collector.cancel()
    }
  }

  /**
   * Bug: the read rule lets someone outside the party read it, instead of the flow ending with
   * PERMISSION_DENIED as the KDoc promises.
   */
  @Test
  fun observeMembers_byAnOutsider_failsWithPermissionDenied() = withTimeoutBlocking {
    signInNewUser(OUTSIDER_APP, Role.EXPLORER)
    val outsiderDb = emulatorClient(OUTSIDER_APP)
    try {
      val outsider = PartyRepositoryFirestore(outsiderDb)

      assertPermissionDenied(runCatching { outsider.observeMembers(reservationId).first() })
    } finally {
      outsiderDb.terminate().await()
    }
  }

  /**
   * Bug: the read rule refuses a member who withdrew, so they no longer see who else was in the
   * party.
   */
  @Test
  fun observeMembers_byAWithdrawnMember_listsTheParty() = withTimeoutBlocking {
    friend.join(reservationId, friendUid).getOrThrow()
    // A later clock, since the rules refuse a withdrawal that leaves updatedAt unchanged
    PartyRepositoryFirestore(friendDb) { WITHDRAWN_AT }
        .withdraw(reservationId, friendUid)
        .getOrThrow()

    val members = friend.observeMembers(reservationId).first { it.size == 2 }

    assertEquals(setOf(explorerUid, friendUid), members.map { it.uid }.toSet())
  }

  /** Bug: a malformed document crashes the listener or ends the flow instead of being skipped. */
  @Test
  fun observeMembers_skipsMalformedDocuments() = withTimeoutBlocking {
    writeBypassingRules(
        "$PARTY_USER/${reservationId}_malformed",
        mapOf("reservationId" to reservationId, "uid" to "malformed", "status" to "GONE"),
    )

    val members = venue.observeMembers(reservationId).first { it.isNotEmpty() }

    assertEquals(listOf(explorerUid), members.map { it.uid })
  }

  /**
   * Bug: the rules refuse to list the party of a reservation the server doesn't have yet, so a
   * listener attached right after creating one offline fails, and the party never shows.
   */
  @Test
  fun observeMembers_ofAReservationCreatedOffline_followsItOnceOnline() = withTimeoutBlocking {
    val questId = createActiveQuest()
    explorerDb.disableNetwork().await()
    val id: String
    val emissions = Channel<List<PartyMember>>(Channel.UNLIMITED)
    val collector: Job
    try {
      id =
          ReservationRepositoryFirestore(explorerDb, confirmTimeoutMs = SHORT_TIMEOUT_MS)
              .createReservation(
                  newPendingReservation(questId, venueId, EXPLORER_NAME, SLOT_START),
                  explorerUid,
              )
              .getOrThrow()
      collector =
          launch(start = CoroutineStart.UNDISPATCHED) {
            explorer.observeMembers(id).collect(emissions::send)
          }
      // The local copy of the creator's membership, before the server has it
      assertEquals(listOf(explorerUid), emissions.receive().map { it.uid })
    } finally {
      explorerDb.enableNetwork().await()
    }
    try {
      explorerDb.waitForPendingWrites().await()

      friend.join(id, friendUid).getOrThrow()

      // A listener the server refused has ended, so this loop fails the test on TIMEOUT_MS
      do {
        val latest = emissions.receive()
      } while (latest.none { it.uid == friendUid })
    } finally {
      collector.cancel()
    }
  }

  /**
   * Has the venue create an active quest, for [exactPartySize] explorers or at least one, with
   * proofs of [proofType], and waits until the server has it; returns its id.
   */
  private suspend fun createActiveQuest(
      exactPartySize: Boolean = false,
      proofType: ProofType = ProofType.PHOTO,
  ): String {
    val quest =
        Quest(
            id = "",
            venueId = venueId,
            radiusMeters = 50,
            title = "Title",
            description = "Description",
            requirements = "Requirements",
            proofType = proofType,
            exactPartySize = exactPartySize,
            reward = null,
            status = QuestStatus.ACTIVE,
            createdAt = 0L,
            updatedAt = 0L,
        )
    val questId = QuestRepositoryFirestore(venueDb).createQuest(quest).getOrThrow()
    venueDb.waitForPendingWrites().await()
    return questId
  }

  /**
   * Has the explorer reserve the venue's quest [questId], which makes them its first member, then
   * waits until the server has the reservation, since the rules read it.
   *
   * @return the reservation's id.
   */
  private suspend fun createPendingReservation(questId: String): String {
    val reservation = newPendingReservation(questId, venueId, EXPLORER_NAME, SLOT_START)
    val id =
        ReservationRepositoryFirestore(explorerDb)
            .createReservation(reservation, explorerUid)
            .getOrThrow()
    explorerDb.waitForPendingWrites().await()
    return id
  }

  /** The reservation's joined count as the server stores it, read by the venue. */
  private suspend fun joinedCount(): Long? =
      venueDb
          .collection(RESERVATIONS)
          .document(reservationId)
          .get(Source.SERVER)
          .await()
          .getLong("joinedCount")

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
    const val PARTY_USER = "party_user"
    const val RESERVATIONS = "reservations"

    const val EXPLORER_APP = "party-test-explorer"
    const val FRIEND_APP = "party-test-friend"
    const val VENUE_APP = "party-test-venue"
    const val OUTSIDER_APP = "party-test-outsider"

    /** The display name signInNewUser gives every profile; the rules require it on reservations. */
    const val EXPLORER_NAME = "Test"

    /** Bounds a whole test: setUp and the test body, plus a margin. */
    const val RULE_TIMEOUT_MS = SETUP_TIMEOUT_MS + TIMEOUT_MS + 5_000L

    /** A confirmation timeout far below [TIMEOUT_MS], so the offline test outlasts it quickly. */
    const val SHORT_TIMEOUT_MS = 500L

    /** Join and withdrawal times; the non-zero ms catch precision loss. */
    const val JOINED_AT = 1_700_000_000_123L
    const val WITHDRAWN_AT = 1_700_000_100_456L

    /** The friend's answer to a text quest. */
    const val TEXT_ANSWER = "Answer"

    /** When the reservation's slot starts, in epoch ms, in the future so the rules accept it. */
    const val SLOT_START = 1_800_000_000_456L
  }
}
