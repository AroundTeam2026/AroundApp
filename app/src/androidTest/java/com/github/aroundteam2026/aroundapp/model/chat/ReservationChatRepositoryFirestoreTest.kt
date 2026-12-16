// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import java.util.Date
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [ReservationChatRepositoryFirestore] on the Auth and Firestore emulators, so
 * firestore.rules apply. A fresh venue and a fresh `JOINED` member of its party chat, each on their
 * own client. The reservations, memberships and chat summaries are written bypassing the rules,
 * since the app only writes them through other flows and the summaries only through a Cloud
 * Function.
 */
@RunWith(AndroidJUnit4::class)
class ReservationChatRepositoryFirestoreTest {
  private lateinit var memberDb: FirebaseFirestore
  private lateinit var venue: String
  private lateinit var member: String
  private lateinit var reservationId: String
  private lateinit var venueChats: ReservationChatRepositoryFirestore
  private lateinit var memberChats: ReservationChatRepositoryFirestore

  @Before
  fun setUp() = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) {
      venue = signInNewUser(VENUE_APP, Role.VENUE)
      member = signInNewUser(MEMBER_APP, Role.EXPLORER)
    }
    memberDb = emulatorClient(MEMBER_APP)
    venueChats = ReservationChatRepositoryFirestore(emulatorClient(VENUE_APP))
    memberChats = ReservationChatRepositoryFirestore(memberDb, confirmTimeoutMs = SHORT_TIMEOUT_MS)
    reservationId = newReservation()
    writeBypassingRules(
        "$PARTY_USER/${reservationId}_$member",
        mapOf(
            RESERVATION_ID to reservationId,
            UID to member,
            STATUS to PartyMemberStatus.JOINED.name,
            JOINED_AT to ago(1.hours),
        ),
    )
  }

  @Test
  fun observeMessages_emitsInOrderAsTheyArrive_withEachSendersRole_skippingMalformed() =
      withTimeoutBlocking {
        writeBypassingRules(
            "$CHATS/$reservationId/$MESSAGES/${UUID.randomUUID()}",
            mapOf(SENDER_UID to member, TEXT to MALFORMED_TEXT),
        )
        val messages =
            async(start = CoroutineStart.UNDISPATCHED) {
              // A pending message's sentAt is the phone's clock, which may not match the server's
              venueChats.observeMessages(reservationId).first { messages ->
                messages.size == 2 && messages.none { it.pendingWrite }
              }
            }

        assertEquals(WriteConfirmation.CONFIRMED, memberChats.send(reservationId, MEMBER_TEXT))
        assertEquals(WriteConfirmation.CONFIRMED, venueChats.send(reservationId, VENUE_TEXT))

        val received = messages.await()
        assertEquals(listOf(MEMBER_TEXT, VENUE_TEXT), received.map { it.text })
        assertEquals(listOf(member, venue), received.map { it.senderUid })
        assertEquals(listOf(Role.EXPLORER, Role.VENUE), received.map { it.senderRole })
      }

  @Test
  fun send_offline_isQueuedAndPendingUntilTheServerHasIt() = withTimeoutBlocking {
    val listener = cacheTheReservation()
    val pending =
        async(start = CoroutineStart.UNDISPATCHED) {
          memberChats.observeMessages(reservationId).first {
            it.singleOrNull()?.pendingWrite == true
          }
        }
    memberDb.disableNetwork().await()
    try {
      assertEquals(WriteConfirmation.QUEUED, memberChats.send(reservationId, MEMBER_TEXT))
      pending.await()
    } finally {
      memberDb.enableNetwork().await()
    }
    memberChats.observeMessages(reservationId).first { it.singleOrNull()?.pendingWrite == false }
    listener.cancel()
  }

  // #1036: a queued message the rules refuse on reconnecting, as its chat closed meanwhile, must
  // reach the caller, which was told it would be sent
  @Test
  fun send_offline_untilTheChatCloses_reportsTheRefusal() = withTimeoutBlocking {
    val listener = cacheTheReservation()
    val pending =
        async(start = CoroutineStart.UNDISPATCHED) {
          memberChats.observeMessages(reservationId).first {
            it.singleOrNull()?.pendingWrite == true
          }
        }
    val refusal = CompletableDeferred<Throwable>()
    memberDb.disableNetwork().await()
    try {
      val sent =
          memberChats.send(reservationId, MEMBER_TEXT, onRefusedLater = { refusal.complete(it) })
      assertEquals(WriteConfirmation.QUEUED, sent)
      pending.await()
      // The chat closes on the server while the member is offline
      writeBypassingRules(
          "$RESERVATIONS/$reservationId",
          mapOf(APPROVED_AT to ago(RESERVATION_CHAT_DURATION + 1.minutes)),
      )
    } finally {
      memberDb.enableNetwork().await()
    }

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (refusal.await() as? FirebaseFirestoreException)?.code,
    )
    listener.cancel()
  }

  @Test
  fun send_failsOnInvalidTextMissingReservationChatNotOpenOrSignedOut() = withTimeoutBlocking {
    val closed = newReservation(approvedAt = ago(RESERVATION_CHAT_DURATION + 1.minutes))
    val pending = newReservation(status = ReservationStatus.PENDING, approvedAt = null)
    val legacy = newReservation(approvedAt = null)

    assertTrue(failureOf { venueChats.send(reservationId, BLANK_TEXT) } is IllegalArgumentException)
    assertTrue(failureOf { venueChats.send(MISSING_ID, VENUE_TEXT) } is NoSuchElementException)
    for (id in listOf(closed, pending, legacy)) {
      assertTrue(failureOf { venueChats.send(id, VENUE_TEXT) } is IllegalStateException)
    }
    // The next test's setUp signs a new member in
    FirebaseAuth.getInstance(memberDb.app).signOut()
    assertTrue(failureOf { memberChats.send(reservationId, MEMBER_TEXT) } is IllegalStateException)
  }

  @Test
  fun observeOpenChatsOf_leavesOutClosedMalformedAndOtherVenuesChats_newestFirst() =
      withTimeoutBlocking {
        val older = UUID.randomUUID().toString()
        val newer = UUID.randomUUID().toString()
        writeBypassingRules("$CHATS/$older", summary(venue, lastMessageAt = ago(30.minutes)))
        writeBypassingRules("$CHATS/$newer", summary(venue, lastMessageAt = ago(1.minutes)))
        writeBypassingRules(
            "$CHATS/${UUID.randomUUID()}",
            summary(venue, closesAt = ago(1.minutes)),
        )
        writeBypassingRules("$CHATS/${UUID.randomUUID()}", summary(OTHER_VENUE))
        writeBypassingRules(
            "$CHATS/${UUID.randomUUID()}",
            mapOf(VENUE_ID to venue, CLOSES_AT to IN_AN_HOUR),
        )
        // Caches every open chat of the venue, so the first emission already holds them all
        emulatorClient(VENUE_APP)
            .collection(CHATS)
            .whereEqualTo(VENUE_ID, venue)
            .get(Source.SERVER)
            .await()

        assertEquals(
            listOf(newer, older),
            venueChats.observeOpenChatsOf(venue).first().map { it.reservationId },
        )
      }

  /**
   * Keeps the member listening to the reservation, as the open chat screen does, so [send] still
   * reads it from the offline cache, and waits until the server's copy is there. Cancel the job
   * returned at the end of the test.
   */
  private suspend fun CoroutineScope.cacheTheReservation(): Job {
    val reservation = memberDb.collection(RESERVATIONS).document(reservationId)
    val listener = launch { reservation.snapshots().collect {} }
    reservation.snapshots().first { it.exists() && !it.metadata.isFromCache }
    return listener
  }

  /**
   * Writes an approved reservation of [venue], or one with [status] and [approvedAt] if given, and
   * returns its id.
   */
  private fun newReservation(
      status: ReservationStatus = ReservationStatus.APPROVED,
      approvedAt: Timestamp? = ago(1.minutes),
  ): String {
    val id = UUID.randomUUID().toString()
    val fields =
        mutableMapOf<String, Any>(
            QUEST_ID to QUEST,
            VENUE_ID to venue,
            SLOT_START to ago(1.hours),
            STATUS to status.name,
            CREATED_AT to ago(1.hours),
            JOINED_COUNT to 1,
        )
    approvedAt?.let { fields[APPROVED_AT] = it }
    writeBypassingRules("$RESERVATIONS/$id", fields)
    return id
  }

  private fun summary(
      venueId: String,
      lastMessageAt: Timestamp = ago(1.minutes),
      closesAt: Timestamp = IN_AN_HOUR,
  ) =
      mapOf(
          VENUE_ID to venueId,
          LAST_MESSAGE_TEXT to VENUE_TEXT,
          LAST_SENDER_UID to member,
          LAST_MESSAGE_AT to lastMessageAt,
          CLOSES_AT to closesAt,
      )

  /** What [block] throws, or null if it returns. */
  private suspend fun failureOf(block: suspend () -> Unit): Throwable? =
      try {
        block()
        null
      } catch (e: Exception) {
        e
      }

  private fun ago(duration: Duration) =
      Timestamp(Date(System.currentTimeMillis() - duration.inWholeMilliseconds))

  private companion object {
    const val VENUE_APP = "reservation-chat-test-venue"
    const val MEMBER_APP = "reservation-chat-test-member"

    /** Short enough for a test that goes offline, long enough for the emulator to answer. */
    const val SHORT_TIMEOUT_MS = 1_000L

    const val MEMBER_TEXT = "running late"
    const val VENUE_TEXT = "no problem"
    const val MALFORMED_TEXT = "no role nor time"
    const val BLANK_TEXT = " "
    const val MISSING_ID = "none"
    const val OTHER_VENUE = "another-venue"
    const val QUEST = "quest"

    const val CHATS = "chats"
    const val MESSAGES = "messages"
    const val RESERVATIONS = "reservations"
    const val PARTY_USER = "party_user"

    const val SENDER_UID = "senderUid"
    const val TEXT = "text"
    const val VENUE_ID = "venueId"
    const val CLOSES_AT = "closesAt"
    const val LAST_MESSAGE_TEXT = "lastMessageText"
    const val LAST_SENDER_UID = "lastSenderUid"
    const val LAST_MESSAGE_AT = "lastMessageAt"
    const val QUEST_ID = "questId"
    const val SLOT_START = "slotStart"
    const val STATUS = "status"
    const val CREATED_AT = "createdAt"
    const val JOINED_COUNT = "joinedCount"
    const val APPROVED_AT = "approvedAt"
    const val RESERVATION_ID = "reservationId"
    const val UID = "uid"
    const val JOINED_AT = "joinedAt"

    val IN_AN_HOUR = Timestamp(Date(System.currentTimeMillis() + 1.hours.inWholeMilliseconds))
  }
}
