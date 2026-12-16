// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.ME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.MINUTE
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.QUEST_ID
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.model.chat.RESERVATION_CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The chat of a reservation at [VENUE_ID], approved at [NOW], as [ME], who made it, and as the
 * venue see it. [LENA] is in the party too.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReservationChatViewModelTest {
  private val dispatcher = UnconfinedTestDispatcher()
  private val clock = { NOW + dispatcher.scheduler.currentTime }
  private val reservations = FakeReservationRepository(now = clock)
  private val chats = FakeReservationChatRepository(ME, clock)
  private val users = FakeUserRepository()
  private val venues = FakeVenueRepository(listOf(testVenue(VENUE_ID, VENUE_NAME)))
  private val auth = FakeAuthRepository(ME)
  private val questRepository =
      FakeQuestRepository(
          initialQuests = listOf(testQuest(QUEST_ID, VENUE_ID, title = QUEST_TITLE))
      )
  private val pictures = FakeUserPictureRepository { byteArrayOf(1, 2, 3) }
  private val decoded = ImageBitmap(2, 2)
  private val reservationId = runBlocking {
    val id =
        reservations
            .createReservation(approvedReservation().copy(explorerName = MY_NAME), ME)
            .getOrThrow()
    reservations.party.join(id, LENA).getOrThrow()
    id
  }

  private val viewModel by lazy { viewModel() }

  private val state
    get() = viewModel.uiState.value

  private fun viewModel(
      uid: String = ME,
      role: Role = Role.EXPLORER,
      chatRepository: ReservationChatRepository = chats,
      reservationRepository: ReservationRepository = reservations,
      partyRepository: PartyRepository = reservations.party,
      venueRepository: VenueRepository = venues,
      quests: QuestRepository = questRepository,
  ) =
      ReservationChatViewModel(
          reservationId,
          role,
          if (uid == ME) auth else FakeAuthRepository(uid),
          chatRepository,
          reservationRepository,
          partyRepository,
          users,
          venueRepository,
          quests,
          pictures,
          clock,
          decode = { decoded },
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    runBlocking { setStatus(ReservationStatus.APPROVED) }
  }

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** The reservation as the reservations' repository has it. */
  private suspend fun reservation() = reservations.observeForVenue(VENUE_ID).first().single()

  /** Moves the reservation to [status], for the chats too, which keep their own copy. */
  private suspend fun setStatus(status: ReservationStatus) {
    reservations.updateStatus(reservationId, status).getOrThrow()
    chats.putReservation(reservation())
  }

  /** Cancels the reservation for the chats only: the server has it before the phone does. */
  private suspend fun cancelOnTheServerFirst() {
    chats.putReservation(reservation().copy(status = ReservationStatus.CANCELLED))
  }

  /** Keeps [chat]'s state collected, as the screen does. */
  private fun TestScope.watch(chat: ReservationChatViewModel = viewModel) {
    backgroundScope.launch { chat.uiState.collect {} }
  }

  private suspend fun createLena(pictureUrl: String? = null) {
    users.createUser(User(LENA, LENA_NAME, Role.EXPLORER, 0L, pictureUrl)).getOrThrow()
  }

  private suspend fun sendAs(uid: String, text: String) {
    chats.currentUid = uid
    chats.send(reservationId, text)
    chats.currentUid = ME
  }

  /** A message from the venue, then one from Lena, who both have a picture. */
  private suspend fun sendWithPictures() {
    createLena(pictures.upload(LENA, Uri.parse("content://lena")).getOrThrow())
    val venuePicture = pictures.upload(VENUE_ID, Uri.parse("content://cafe")).getOrThrow()
    venues.setPicture(VENUE_ID, venuePicture).getOrThrow()
    sendAs(VENUE_ID, "See you Friday")
    sendAs(LENA, "Great!")
  }

  private fun typeAndSend(text: String) {
    viewModel.setInput(text)
    viewModel.send()
  }

  @Test
  fun eachMessageHasItsSendersNameAndWhetherTheVenueSentIt() = test {
    createLena()
    sendAs(VENUE_ID, "See you Friday")
    advanceTimeBy(1_000)
    sendAs(LENA, "Great!")
    advanceTimeBy(1_000)
    sendAs(ME, "Thanks")
    watch()

    assertEquals(ChatStatus.LOADED, state.status)
    assertEquals(listOf("See you Friday", "Great!", "Thanks"), state.messages.map { it.text })
    assertEquals(listOf(VENUE_NAME, LENA_NAME, null), state.messages.map { it.senderName })
    assertEquals(listOf(true, false, false), state.messages.map { it.fromVenue })
    assertEquals(listOf(false, false, true), state.messages.map { it.mine })
    assertEquals(VENUE_NAME, state.venueName)
  }

  @Test
  fun theVenueSeesItsOwnMessagesAsMine() = test {
    createLena()
    sendAs(VENUE_ID, "See you Friday")
    sendAs(LENA, "Great!")
    val chat = viewModel(VENUE_ID, Role.VENUE)
    watch(chat)

    val messages = chat.uiState.value.messages
    assertEquals(listOf(true, false), messages.map { it.mine })
    assertEquals(listOf(true, false), messages.map { it.fromVenue })
    assertEquals(LENA_NAME, messages.last().senderName)
    assertFalse(chat.uiState.value.closed)
  }

  // The venue's header (#874): the quest, the party's leader and size, and the slot
  @Test
  fun theVenueGetsTheQuestTitleAndTheParty_andTheSizeFollowsJoinsAndLeaves() = test {
    val chat = viewModel(VENUE_ID, Role.VENUE)
    watch(chat)

    val header = chat.uiState.value
    assertTrue(header.forVenue)
    assertEquals(QUEST_TITLE, header.questTitle)
    assertEquals(MY_NAME, header.leaderName)
    assertEquals(2, header.partySize)
    assertEquals(approvedReservation().slotStart, header.slotStart)

    reservations.party.join(reservationId, NORA).getOrThrow()

    assertEquals(3, chat.uiState.value.partySize)

    reservations.party.withdraw(reservationId, NORA).getOrThrow()

    assertEquals(2, chat.uiState.value.partySize)
  }

  // As the venue's Messages name the leader, so a rename shows the same name in both
  @Test
  fun theLeaderIsNamedByTheirProfile_ratherThanAsStoredWithTheReservation() = test {
    users.createUser(User(ME, RENAMED, Role.EXPLORER, 0L)).getOrThrow()
    // Lena joined at the instant the reservation was made, like its creator, which only happens on
    // the fakes' clock: here she joins a minute later, so only the creator leads
    val lenaLater =
        object : PartyRepository by reservations.party {
          override fun observeMembers(reservationId: String): Flow<List<PartyMember>> =
              reservations.party.observeMembers(reservationId).map { members ->
                members.map { if (it.uid == LENA) it.copy(joinedAt = it.joinedAt + MINUTE) else it }
              }
        }
    val chat = viewModel(VENUE_ID, Role.VENUE, partyRepository = lenaLater)
    watch(chat)

    assertEquals(RENAMED, chat.uiState.value.leaderName)
  }

  @Test
  fun aPartyThatCannotBeRead_countsNobody_andNamesTheLeaderAsStored() = test {
    val noParty =
        object : PartyRepository by reservations.party {
          override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = failing()
        }
    val chat = viewModel(VENUE_ID, Role.VENUE, partyRepository = noParty)
    watch(chat)

    assertEquals(ChatStatus.LOADED, chat.uiState.value.status)
    assertEquals(0, chat.uiState.value.partySize)
    assertEquals(MY_NAME, chat.uiState.value.leaderName)
  }

  // A member reads the chat under the quest in Quest details, so its title is no use there
  @Test
  fun aMemberGetsNoQuestTitle_andTheQuestIsNeverRead() = test {
    var reads = 0
    val chat =
        viewModel(
            quests =
                ScriptedQuestRepository(
                    quest = {
                      reads++
                      null
                    }
                )
        )
    watch(chat)

    assertFalse(chat.uiState.value.forVenue)
    assertNull(chat.uiState.value.questTitle)
    assertEquals(0, reads)
  }

  @Test
  fun aQuestThatCannotBeRead_leavesTheTitleOut_andTheChatStillLoads() = test {
    sendAs(LENA, "Great!")
    val quests = ScriptedQuestRepository(quest = { throw IOException("offline") })
    val chat = viewModel(VENUE_ID, Role.VENUE, quests = quests)
    watch(chat)

    assertEquals(ChatStatus.LOADED, chat.uiState.value.status)
    assertNull(chat.uiState.value.questTitle)
    assertEquals(listOf("Great!"), chat.uiState.value.messages.map { it.text })
  }

  // A deleted quest reads as none, and the screen then says the quest is unavailable
  @Test
  fun aDeletedQuest_leavesTheTitleOut() = test {
    val chat = viewModel(VENUE_ID, Role.VENUE, quests = ScriptedQuestRepository(quest = { null }))
    watch(chat)

    assertEquals(ChatStatus.LOADED, chat.uiState.value.status)
    assertNull(chat.uiState.value.questTitle)
  }

  @Test
  fun aBlankQuestTitle_isLeftOut() = test {
    val untitled = testQuest(QUEST_ID, VENUE_ID, title = " ")
    val chat =
        viewModel(VENUE_ID, Role.VENUE, quests = ScriptedQuestRepository(quest = { untitled }))
    watch(chat)

    assertNull(chat.uiState.value.questTitle)
  }

  @Test
  fun eachSenderHasTheirPicture() = test {
    sendWithPictures()
    watch()

    assertEquals(2, state.messages.size)
    state.messages.forEach { assertSame(decoded, it.senderPicture) }
  }

  @Test
  fun aPictureThatFailsToDownload_leavesOnlyThePictureOut() = test {
    sendWithPictures()
    pictures.failure = IOException("offline")
    watch()

    assertEquals(listOf(VENUE_NAME, LENA_NAME), state.messages.map { it.senderName })
    state.messages.forEach { assertNull(it.senderPicture) }
  }

  @Test
  fun aMemberWhoLeftTheParty_keepsTheirNameOnTheirMessages() = test {
    createLena()
    sendAs(LENA, "I can't come")
    watch()

    reservations.party.withdraw(reservationId, LENA).getOrThrow()

    assertEquals(listOf(LENA_NAME), state.messages.map { it.senderName })
  }

  @Test
  fun namesThatCannotBeRead_areLeftOutAndTheMessagesStillShow() = test {
    createLena()
    sendAs(VENUE_ID, "See you Friday")
    sendAs(LENA, "Great!")
    val noParty =
        object : PartyRepository by reservations.party {
          override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = failing()
        }
    val noVenue =
        object : VenueRepository by venues {
          override fun observeVenue(venueId: String): Flow<Venue?> = failing()
        }
    val chat = viewModel(partyRepository = noParty, venueRepository = noVenue)
    watch(chat)

    assertEquals(ChatStatus.LOADED, chat.uiState.value.status)
    assertEquals(listOf(null, null), chat.uiState.value.messages.map { it.senderName })
    assertEquals(listOf(true, false), chat.uiState.value.messages.map { it.fromVenue })
    assertNull(chat.uiState.value.venueName)
  }

  @Test
  fun theTimeLeft_isRefreshedEveryMinute() = test {
    watch()
    assertEquals(RESERVATION_CHAT_DURATION, state.timeLeft)
    assertEquals(NOW + RESERVATION_CHAT_DURATION.inWholeMilliseconds, state.closesAt)

    advanceTimeBy(1.minutes)
    runCurrent()

    assertEquals(RESERVATION_CHAT_DURATION - 1.minutes, state.timeLeft)
    assertFalse(state.closed)
  }

  // Opened partway through a minute, so only a last, shorter wait reaches the closing time
  @Test
  fun atItsClosingTime_theChatIsReadOnlyWithoutReopeningTheScreen() = test {
    sendAs(LENA, "Great!")
    advanceTimeBy(30.seconds)
    watch()
    viewModel.setInput("Still there?")

    advanceTimeBy(RESERVATION_CHAT_DURATION - 30.seconds)
    runCurrent()
    viewModel.send()

    assertTrue(state.closed)
    assertFalse(state.canSend)
    assertFalse(state.sendFailed)
    assertEquals(Duration.ZERO, state.timeLeft)
    assertEquals("Still there?", state.input)
    assertEquals(listOf("Great!"), state.messages.map { it.text })
  }

  @Test
  fun cancellingTheReservation_closesTheChatAtOnceAndKeepsItsMessages() = test {
    sendAs(LENA, "Great!")
    watch()
    assertFalse(state.closed)

    setStatus(ReservationStatus.CANCELLED)

    assertTrue(state.closed)
    assertEquals(Duration.ZERO, state.timeLeft)
    assertEquals(listOf("Great!"), state.messages.map { it.text })
  }

  @Test
  fun leavingTheParty_closesTheChatAndHidesItsMessages() = test {
    sendAs(ME, "I can't come")
    // The party's creator can't leave it, so as Lena
    val chat = viewModel(LENA)
    watch(chat)
    assertEquals(1, chat.uiState.value.messages.size)

    reservations.party.withdraw(reservationId, LENA).getOrThrow()

    assertEquals(
        ReservationChatUiState(status = ChatStatus.LOADED, closed = true),
        chat.uiState.value,
    )
  }

  // The rules can stop the messages before the reservation leaves the member's list
  @Test
  fun leavingTheParty_closesTheChatEvenIfItsMessagesFailedFirst() = test {
    val chat = viewModel(LENA, chatRepository = messagesFrom { failing() })
    watch(chat)
    assertEquals(ChatStatus.FAILED, chat.uiState.value.status)

    reservations.party.withdraw(reservationId, LENA).getOrThrow()

    assertEquals(
        ReservationChatUiState(status = ChatStatus.LOADED, closed = true),
        chat.uiState.value,
    )
  }

  @Test
  fun send_sendsTheTrimmedTextAndClearsTheInput() = test {
    watch()
    viewModel.setInput("  On our way  ")
    assertTrue(state.canSend)

    viewModel.send()

    assertEquals("", state.input)
    assertEquals(listOf("On our way"), state.messages.map { it.text })
  }

  @Test
  fun send_ofABlankOrTooLongText_sendsNothing() = test {
    watch()
    for (text in listOf(" \n ", "a".repeat(MAX_MESSAGE_LENGTH + 1))) {
      typeAndSend(text)

      assertFalse(state.canSend)
      assertEquals(text, state.input)
    }
    assertEquals(emptyList<ReservationChatMessageItem>(), state.messages)
  }

  @Test
  fun send_offline_showsTheMessageAsWaitingUntilTheServerHasIt() = test {
    watch()
    chats.offline = true

    typeAndSend("On our way")
    assertEquals(listOf(true), state.messages.map { it.pending })
    assertFalse(state.sendFailed)

    chats.offline = false
    assertEquals(listOf(false), state.messages.map { it.pending })
    assertEquals(listOf(false), state.messages.map { it.notSent })
    assertFalse(state.sendFailed)
  }

  // #1036: a message that waited to send, refused once the phone is back online
  @Test
  fun aQueuedMessageRefusedAfterTheChatClosed_staysAsNotSent() = test {
    watch()
    chats.offline = true
    typeAndSend("Still there?")
    advanceTimeBy(RESERVATION_CHAT_DURATION)
    runCurrent()
    assertTrue(state.closed)

    chats.offline = false

    val message = state.messages.single()
    assertEquals("Still there?", message.text)
    assertTrue(message.mine)
    assertTrue(message.notSent)
    assertFalse(message.pending)
    // The field is gone once closed, so the text isn't given back
    assertEquals("", state.input)
    assertFalse(state.sendFailed)
  }

  @Test
  fun aQueuedMessageRefusedWhileTheChatIsOpen_comesBackToTheInputWithTheError() = test {
    watch()
    chats.offline = true
    typeAndSend("On our way")
    cancelOnTheServerFirst()

    chats.offline = false

    assertFalse(state.closed)
    assertEquals(listOf(true), state.messages.map { it.notSent })
    assertEquals("On our way", state.input)
    assertTrue(state.sendFailed)
  }

  @Test
  fun theVenuesRefusedMessage_showsAsTheVenuesOwn() = test {
    val chat = viewModel(VENUE_ID, Role.VENUE)
    watch(chat)
    chats.currentUid = VENUE_ID
    chats.offline = true
    chat.setInput("Your table is ready")
    chat.send()
    cancelOnTheServerFirst()

    chats.offline = false

    val message = chat.uiState.value.messages.single()
    assertTrue(message.notSent)
    assertTrue(message.mine)
    assertTrue(message.fromVenue)
    assertEquals(VENUE_NAME, message.senderName)
  }

  @Test
  fun aRefusedMessage_keepsItsPlaceAmongTheOthers() = test {
    watch()
    chats.offline = true
    typeAndSend("First")
    cancelOnTheServerFirst()
    chats.offline = false
    chats.putReservation(reservation())
    advanceTimeBy(1.seconds)

    sendAs(LENA, "Later")

    assertEquals(listOf("First", "Later"), state.messages.map { it.text })
    assertEquals(listOf(true, false), state.messages.map { it.notSent })
  }

  @Test
  fun aFailedSend_keepsTheTextAndShowsAnErrorUntilSentAgain() = test {
    watch()
    chats.forcedFailure = IOException("backend down")

    typeAndSend("On our way")
    assertTrue(state.sendFailed)
    assertEquals("On our way", state.input)

    chats.forcedFailure = null
    viewModel.send()
    assertFalse(state.sendFailed)
    assertEquals("", state.input)
    assertEquals(listOf("On our way"), state.messages.map { it.text })
  }

  @Test
  fun clearSendError_hidesTheError() = test {
    watch()
    chats.forcedFailure = IOException("backend down")
    typeAndSend("On our way")

    viewModel.clearSendError()

    assertFalse(state.sendFailed)
    assertEquals("On our way", state.input)
  }

  @Test
  fun untilTheChatIsRead_theStateIsLoadingAndNothingIsSent() = test {
    val chat = viewModel(chatRepository = messagesFrom { flow { awaitCancellation() } })
    watch(chat)

    chat.setInput("Hi")
    chat.send()

    assertEquals(ChatStatus.LOADING, chat.uiState.value.status)
    assertEquals("Hi", chat.uiState.value.input)
  }

  @Test
  fun messagesThatCannotBeRead_failTheChatUntilRetry() = test {
    var listens = 0
    val flaky = messagesFrom { if (++listens == 1) failing() else chats.observeMessages(it) }
    val chat = viewModel(chatRepository = flaky)
    watch(chat)
    assertEquals(ChatStatus.FAILED, chat.uiState.value.status)

    chat.retry()
    assertEquals(ChatStatus.LOADED, chat.uiState.value.status)

    // Nothing to retry any more
    chat.retry()
    assertEquals(2, listens)
  }

  @Test
  fun aReservationThatCannotBeRead_failsTheChat() = test {
    val noReservations =
        object : ReservationRepository by reservations {
          override fun observeForExplorer(uid: String): Flow<List<Reservation>> = failing()
        }
    val chat = viewModel(reservationRepository = noReservations)
    watch(chat)

    assertEquals(ChatStatus.FAILED, chat.uiState.value.status)
  }

  @Test
  fun signingOut_stopsShowingTheChatAndSendsNothing() = test {
    sendAs(LENA, "Great!")
    watch()
    viewModel.setInput("Bye")

    auth.signOut()
    viewModel.send()

    assertEquals(ChatStatus.FAILED, state.status)
    assertEquals(emptyList<ReservationChatMessageItem>(), state.messages)
    assertEquals(1, chats.observeMessages(reservationId).first().size)
  }

  /** [chats] whose messages come from [messages], given the reservation's id. */
  private fun messagesFrom(messages: (String) -> Flow<List<ReservationChatMessage>>) =
      object : ReservationChatRepository by chats {
        override fun observeMessages(reservationId: String) = messages(reservationId)
      }

  private companion object {
    const val VENUE_NAME = "Café Lumen"
    const val QUEST_TITLE = "Find the hidden fox"
    const val MY_NAME = "Camille D."
    const val RENAMED = "Camille Dupont"
    const val NORA = "nora"

    /** A listener the backend stops. */
    fun <T> failing(): Flow<T> = flow { throw IOException("listener stopped") }
  }
}
