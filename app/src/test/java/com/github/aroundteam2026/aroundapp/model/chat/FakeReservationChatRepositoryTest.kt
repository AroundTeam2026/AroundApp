// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.APPROVED_AT
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.EXPLORER_UID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.OTHER_RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests [FakeReservationChatRepository] against the [ReservationChatRepository] contract. */
class FakeReservationChatRepositoryTest {
  private var clock = APPROVED_AT
  private val repository = FakeReservationChatRepository(EXPLORER_UID, now = { clock })

  @Before fun setUp() = repository.putReservation(approvedReservation())

  private suspend fun messages() = repository.observeMessages(RESERVATION_ID).first()

  private suspend fun openChats() = repository.observeOpenChatsOf(VENUE_ID).first()

  /** Asserts that sending [text] throws a [T] and stores nothing. */
  private inline fun <reified T : Throwable> assertRefused(
      text: String = TEXT,
      reservationId: String = RESERVATION_ID,
  ): T {
    val error = assertThrows(T::class.java) { runBlocking { repository.send(reservationId, text) } }
    val stored = runBlocking { repository.observeMessages(reservationId).first() }
    assertEquals(emptyList<ReservationChatMessage>(), stored)
    return error
  }

  @Test
  fun send_storesTheMessagesOldestFirstWithTheirSendersRole() =
      runBlocking<Unit> {
        assertEquals(WriteConfirmation.CONFIRMED, repository.send(RESERVATION_ID, TEXT))
        clock += ChatFixtures.MINUTE
        repository.currentUid = VENUE_ID
        repository.send(RESERVATION_ID, REPLY)

        assertEquals(
            listOf(
                ReservationChatMessage("m0", EXPLORER_UID, Role.EXPLORER, TEXT, APPROVED_AT),
                ReservationChatMessage("m1", VENUE_ID, Role.VENUE, REPLY, clock),
            ),
            messages(),
        )
      }

  @Test
  fun send_offline_isQueuedAndPendingUntilBackOnline() =
      runBlocking<Unit> {
        repository.offline = true

        assertEquals(WriteConfirmation.QUEUED, repository.send(RESERVATION_ID, TEXT))
        assertTrue(messages().single().pendingWrite)
        assertEquals(emptyList<ReservationChatSummary>(), openChats())
        repository.offline = false
        assertFalse(messages().single().pendingWrite)
        assertEquals(TEXT, openChats().single().lastMessageText)
      }

  // #1036: as the rules do, once the chat has closed
  @Test
  fun send_offline_untilTheChatCloses_isRefusedOnReconnectAndRemoved() =
      runBlocking<Unit> {
        repository.send(RESERVATION_ID, REPLY)
        repository.offline = true
        val refusals = mutableListOf<Throwable>()
        repository.send(RESERVATION_ID, TEXT, onRefusedLater = { refusals += it })
        clock = CLOSES_AT

        repository.offline = false

        assertTrue(refusals.single() is IllegalStateException)
        // A message the server already had stays
        assertEquals(listOf(REPLY), messages().map { it.text })
      }

  @Test
  fun send_offline_confirmedOnReconnect_isNeverRefused() =
      runBlocking<Unit> {
        repository.offline = true
        var refused = false
        repository.send(RESERVATION_ID, TEXT, onRefusedLater = { refused = true })

        repository.offline = false

        assertFalse(refused)
        assertEquals(listOf(TEXT), messages().map { it.text })
      }

  @Test
  fun send_aBlankText_isRefused() {
    assertRefused<IllegalArgumentException>(text = " ")
  }

  @Test
  fun send_aTooLongText_isRefused() {
    assertRefused<IllegalArgumentException>(text = "a".repeat(MAX_MESSAGE_LENGTH + 1))
  }

  @Test
  fun send_theLongestText_isAccepted() =
      runBlocking<Unit> {
        val longest = "a".repeat(MAX_MESSAGE_LENGTH)
        repository.send(RESERVATION_ID, longest)

        assertEquals(longest, messages().single().text)
      }

  @Test
  fun send_afterTheClosingTime_isRefused() {
    clock = CLOSES_AT

    assertRefused<IllegalStateException>()
  }

  @Test
  fun send_whenTheReservationIsNotApproved_isRefused() {
    for (status in ReservationStatus.entries - ReservationStatus.APPROVED) {
      repository.putReservation(approvedReservation().copy(status = status))

      assertRefused<IllegalStateException>()
    }
  }

  @Test
  fun send_toAnUnknownReservation_isRefused() {
    assertRefused<NoSuchElementException>(reservationId = OTHER_RESERVATION_ID)
  }

  @Test
  fun send_whenFailureIsForced_throwsIt() {
    val failure = IllegalStateException(FAILURE)
    repository.forcedFailure = failure

    assertEquals(failure, assertRefused<IllegalStateException>())
  }

  @Test
  fun observeMessages_ofAClosedChat_keepsThem() =
      runBlocking<Unit> {
        repository.send(RESERVATION_ID, TEXT)
        clock = CLOSES_AT

        assertEquals(TEXT, messages().single().text)
      }

  @Test
  fun observeOpenChatsOf_summarizesTheVenuesChatsLatestMessageFirst() =
      runBlocking<Unit> {
        repository.putReservation(approvedReservation(OTHER_RESERVATION_ID))
        repository.putReservation(approvedReservation(ELSEWHERE_ID, OTHER_VENUE_ID))
        repository.putReservation(approvedReservation(SILENT_ID))
        repository.send(RESERVATION_ID, TEXT)
        repository.send(ELSEWHERE_ID, TEXT)
        clock += ChatFixtures.MINUTE
        repository.send(OTHER_RESERVATION_ID, TEXT)
        clock += ChatFixtures.MINUTE
        repository.currentUid = VENUE_ID
        repository.send(RESERVATION_ID, REPLY)

        val latest =
            ReservationChatSummary(
                reservationId = RESERVATION_ID,
                venueId = VENUE_ID,
                lastMessageText = REPLY,
                lastSenderUid = VENUE_ID,
                lastMessageAt = clock,
                closesAt = CLOSES_AT,
            )
        assertEquals(latest, openChats().first())
        assertEquals(
            listOf(RESERVATION_ID, OTHER_RESERVATION_ID),
            openChats().map { it.reservationId },
        )
      }

  /** The same message as the last one of observeMessages, also with a fixed clock. */
  @Test
  fun observeOpenChatsOf_withMessagesSentAtTheSameTime_showsTheSecond() =
      runBlocking<Unit> {
        repository.send(RESERVATION_ID, TEXT)
        repository.send(RESERVATION_ID, REPLY)

        assertEquals(REPLY, openChats().single().lastMessageText)
        assertEquals(REPLY, messages().last().text)
      }

  @Test
  fun observeOpenChatsOf_leavesOutClosedAndCancelledChats() =
      runBlocking<Unit> {
        repository.send(RESERVATION_ID, TEXT)
        assertEquals(1, openChats().size)

        repository.putReservation(approvedReservation().copy(status = ReservationStatus.CANCELLED))
        assertEquals(emptyList<ReservationChatSummary>(), openChats())

        repository.putReservation(approvedReservation())
        clock = CLOSES_AT
        assertEquals(emptyList<ReservationChatSummary>(), openChats())
      }

  private companion object {
    /** A reservation at [OTHER_VENUE_ID]. */
    const val ELSEWHERE_ID = "elsewhere"
    const val OTHER_VENUE_ID = "museum"
    /** A reservation whose chat has no messages. */
    const val SILENT_ID = "silent"
    const val FAILURE = "backend down"
    const val TEXT = "We're running late"
    const val REPLY = "No problem"
    val CLOSES_AT = APPROVED_AT + RESERVATION_CHAT_DURATION.inWholeMilliseconds
  }
}
