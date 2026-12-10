// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.RESERVATION_CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatSummary
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The venue's open chats (#873): the chats of the venue [VENUE_ID] with a message, each with the
 * party leader, the quest and the newest message, as the S9 frames (#865) show them.
 */
// Robolectric for the decoded pictures, which are Android bitmaps
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class)
class VenueMessagesViewModelTest {
  // Unconfined, so that a test sees every state the ViewModel goes through, not only the last
  private val dispatcher = UnconfinedTestDispatcher()

  /** The repositories' clock, and the time the ViewModel is told it is. */
  private var clock = NOW
  private val now = MutableStateFlow(NOW)
  private val reservations = FakeReservationRepository({ clock })
  private val chats = FakeReservationChatRepository(VENUE_ID) { clock }
  private val quests =
      FakeQuestRepository(
          initialQuests =
              listOf(
                  testQuest(FOX, VENUE_ID, title = FOX_TITLE),
                  testQuest(BRUNCH, VENUE_ID, title = BRUNCH_TITLE),
              )
      )
  private val users = FakeUserRepository()
  private val pictures = FakeUserPictureRepository { byteArrayOf(1) }
  private val decoded = ImageBitmap(2, 2)

  /** Every state of the ViewModel [watched] saw. */
  private val states = mutableListOf<VenueMessagesUiState>()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  private fun viewModel(
      auth: AuthRepository = FakeAuthRepository(VENUE_ID),
      chatRepository: ReservationChatRepository = chats,
      reservationRepository: ReservationRepository = reservations,
      questRepository: QuestRepository = quests,
      partyRepository: PartyRepository = reservations.party,
      userRepository: UserRepository = users,
  ) =
      VenueMessagesViewModel(
          auth,
          chatRepository,
          reservationRepository,
          questRepository,
          partyRepository,
          userRepository,
          pictures,
          now,
          decode = { decoded },
      )

  /** A ViewModel collected for the rest of the test, as the screen does. */
  private fun TestScope.watched(viewModel: VenueMessagesViewModel = viewModel()) = viewModel.also {
    backgroundScope.launch { it.uiState.collect { state -> states += state } }
  }

  private val VenueMessagesViewModel.rows
    get() = uiState.value.rows

  private suspend fun profile(uid: String, name: String, picture: String? = null) {
    users.createUser(User(uid, name, Role.EXPLORER, createdAt = 0L, pictureUrl = picture))
  }

  /**
   * [leader]'s reservation of [questId], with [storedName] as the name kept with it, approved at
   * [at] so that its chat opens then. Returns its id.
   */
  private suspend fun approvedBy(
      leader: String,
      questId: String = FOX,
      at: Long = NOW,
      storedName: String = "",
      venueId: String = VENUE_ID,
  ): String {
    clock = at
    val id =
        reservations
            .createReservation(
                approvedReservation(venueId = venueId)
                    .copy(questId = questId, explorerName = storedName),
                leader,
            )
            .getOrThrow()
    reservations.updateStatus(id, ReservationStatus.APPROVED).getOrThrow()
    shareWithChats(id, venueId)
    return id
  }

  /** Gives the chats the stored copy of the reservation [id], which they keep their own of. */
  private suspend fun shareWithChats(id: String, venueId: String = VENUE_ID) {
    chats.putReservation(reservations.observeForVenue(venueId).first().single { it.id == id })
  }

  /** [uid]'s message [text] in the chat of [id], at the time [at]. */
  private suspend fun say(id: String, uid: String, text: String, at: Long = clock) {
    clock = at
    chats.currentUid = uid
    chats.send(id, text)
  }

  /** The time the chat of [id], approved at [approvedAt], closes. */
  private fun closesAt(approvedAt: Long) =
      approvedAt + RESERVATION_CHAT_DURATION.inWholeMilliseconds

  @Test
  fun itLoadsThenListsTheOpenChatsNewestFirstWithLeaderQuestAndLastMessage() = test {
    val viewModel = viewModel()
    assertEquals(VenueMessagesUiState(), viewModel.uiState.value)
    watched(viewModel)
    // Nothing to list is a loaded list, not a loading one
    assertEquals(VenueMessagesUiState(ChatStatus.LOADED, emptyList(), NOW), viewModel.uiState.value)

    profile(LENA, LENA_NAME)
    profile(YUSUF, YUSUF_NAME)
    val older = approvedBy(LENA, FOX)
    say(older, LENA, "Can we bring a 4th friend?", at = NOW + 1 * SECOND)
    val newer = approvedBy(YUSUF, BRUNCH, at = NOW + 2 * SECOND)
    say(newer, VENUE_ID, "We kept the big table", at = NOW + 3 * SECOND)

    assertEquals(
        listOf(
            VenueMessageRow(
                newer,
                YUSUF_NAME,
                null,
                null,
                BRUNCH_TITLE,
                "We kept the big table",
                lastMessageByVenue = true,
                lastMessageAt = NOW + 3 * SECOND,
            ),
            VenueMessageRow(
                older,
                LENA_NAME,
                null,
                null,
                FOX_TITLE,
                "Can we bring a 4th friend?",
                lastMessageByVenue = false,
                lastMessageAt = NOW + 1 * SECOND,
            ),
        ),
        viewModel.rows,
    )
  }

  @Test
  fun aNewMessageMovesItsChatToTheTopAndSaysWhoWroteIt() = test {
    val viewModel = watched()
    val first = approvedBy(LENA)
    val second = approvedBy(YUSUF, at = NOW + 1 * SECOND)
    say(first, LENA, "Hello", at = NOW + 2 * SECOND)
    say(second, YUSUF, "Hi there", at = NOW + 3 * SECOND)
    assertEquals(listOf(second, first), viewModel.rows.map { it.reservationId })

    say(first, VENUE_ID, "Welcome!", at = NOW + 4 * SECOND)

    assertEquals(listOf(first, second), viewModel.rows.map { it.reservationId })
    assertEquals(listOf("Welcome!", "Hi there"), viewModel.rows.map { it.lastMessage })
    assertEquals(listOf(true, false), viewModel.rows.map { it.lastMessageByVenue })
  }

  // The frames list a chat with its first message: a chat nobody wrote in isn't there yet
  @Test
  fun anApprovedReservationWithoutAMessageIsNotListed() = test {
    val viewModel = watched()
    val quiet = approvedBy(LENA)
    approvedBy(YUSUF, at = NOW + 1 * SECOND).also { say(it, YUSUF, "Hi", at = NOW + 2 * SECOND) }

    assertEquals(1, viewModel.rows.size)
    assertTrue(viewModel.rows.none { it.reservationId == quiet })
  }

  @Test
  fun itListsOnlyTheSignedInVenuesChats() = test {
    val viewModel = watched()
    val mine = approvedBy(LENA).also { say(it, LENA, "Hi") }
    val theirs = approvedBy(YUSUF, venueId = OTHER_VENUE)
    say(theirs, YUSUF, "Hello")

    assertEquals(listOf(mine), viewModel.rows.map { it.reservationId })
  }

  @Test
  fun theLeaderIsWhoMadeTheReservationNotAnotherMemberOfTheParty() = test {
    profile(LENA, LENA_NAME)
    profile(YUSUF, YUSUF_NAME)
    val viewModel = watched()
    // Yusuf made it, and Lena, first in the alphabet, joined later
    val id = approvedBy(YUSUF)
    clock = NOW + 1 * SECOND
    reservations.party.join(id, LENA).getOrThrow()
    say(id, LENA, "Hi")

    assertEquals(listOf(YUSUF_NAME), viewModel.rows.map { it.leaderName })
  }

  @Test
  fun theLeaderShowsByTheirProfileAndFollowsItsChanges() = test {
    profile(LENA, LENA_NAME)
    val viewModel = watched()
    // The name stored with the reservation is only a fallback
    val id = approvedBy(LENA, storedName = "Lena at booking")
    say(id, LENA, "Hi")
    assertEquals(LENA_NAME, viewModel.rows.single().leaderName)

    users.updateProfile(LENA, "Lena Meier", null)

    assertEquals("Lena Meier", viewModel.rows.single().leaderName)
  }

  @Test
  fun withoutAUsableProfileTheLeaderIsNamedByTheReservationOrNot() = test {
    profile(LENA, "  ")
    val viewModel = watched()
    val unnamedProfile = approvedBy(LENA, storedName = "Lena at booking")
    val noProfile = approvedBy(YUSUF, storedName = "Yusuf at booking", at = NOW + 1 * SECOND)
    val nothing = approvedBy(OTHER_EXPLORER, at = NOW + 2 * SECOND)
    say(unnamedProfile, VENUE_ID, "Hi", at = NOW + 3 * SECOND)
    say(noProfile, VENUE_ID, "Hi", at = NOW + 4 * SECOND)
    say(nothing, VENUE_ID, "Hi", at = NOW + 5 * SECOND)

    // A blank name is no name, and no name is null rather than an empty row title
    assertEquals(
        listOf(null, "Yusuf at booking", "Lena at booking"),
        viewModel.rows.map { it.leaderName },
    )
  }

  // The venue still sees the chat, and can still open it, though a listener lags or refuses
  @Test
  fun aChatWhoseReservationIsNotKnownStillShowsWithoutLeaderOrQuest() = test {
    val viewModel = watched()
    chats.putReservation(approvedReservation("unknown").copy(approvedAt = NOW))
    say("unknown", LENA, "Hello?")

    assertEquals(
        listOf(VenueMessageRow("unknown", null, null, null, null, "Hello?", false, NOW)),
        viewModel.rows,
    )
  }

  @Test
  fun theQuestTitleFollowsTheQuestAndIsMissingOnceItIsGone() = test {
    val viewModel = watched()
    val id = approvedBy(LENA, FOX)
    val gone = approvedBy(YUSUF, "deleted-quest", at = NOW + 1 * SECOND)
    say(id, LENA, "Hi", at = NOW + 2 * SECOND)
    say(gone, YUSUF, "Hi", at = NOW + 3 * SECOND)
    assertEquals(listOf(null, FOX_TITLE), viewModel.rows.map { it.questTitle })

    quests.updateQuest(testQuest(FOX, VENUE_ID, title = "Find the fox"))

    assertEquals(listOf(null, "Find the fox"), viewModel.rows.map { it.questTitle })
  }

  @Test
  fun aChatLeavesTheListWhenItClosesNotBefore() = test {
    val viewModel = watched()
    val id = approvedBy(LENA, at = NOW)
    say(id, LENA, "Hi")

    now.value = closesAt(NOW) - 1
    assertEquals(listOf(id), viewModel.rows.map { it.reservationId })
    assertEquals(now.value, viewModel.uiState.value.now)

    now.value = closesAt(NOW)
    assertEquals(emptyList<VenueMessageRow>(), viewModel.rows)
    assertEquals(
        VenueMessagesUiState(ChatStatus.LOADED, emptyList(), closesAt(NOW)),
        viewModel.uiState.value,
    )
  }

  @Test
  fun aCancelledReservationsChatLeavesAtOnce() = test {
    val viewModel = watched()
    val cancelled = approvedBy(LENA)
    val kept = approvedBy(YUSUF, at = NOW + 1 * SECOND)
    say(cancelled, LENA, "Hi", at = NOW + 2 * SECOND)
    say(kept, YUSUF, "Hi", at = NOW + 3 * SECOND)

    clock = NOW + 4 * SECOND
    reservations.updateStatus(cancelled, ReservationStatus.CANCELLED).getOrThrow()
    shareWithChats(cancelled)

    assertEquals(listOf(kept), viewModel.rows.map { it.reservationId })
  }

  @Test
  fun theLeadersPictureShowsOnceDownloadedAndIsDownloadedOnce() = test {
    val location = pictures.upload(LENA, Uri.parse("content://lena")).getOrThrow()
    profile(LENA, LENA_NAME, location)
    profile(YUSUF, YUSUF_NAME)
    val viewModel = watched()
    val withPicture = approvedBy(LENA)
    val without = approvedBy(YUSUF, at = NOW + 1 * SECOND)
    say(withPicture, LENA, "Hi", at = NOW + 2 * SECOND)
    say(without, YUSUF, "Hi", at = NOW + 3 * SECOND)
    // Every tick and message builds the list again, from the same picture
    now.value = NOW + 1.minutes.inWholeMilliseconds
    say(withPicture, LENA, "Again", at = NOW + 4 * SECOND)

    assertEquals(listOf(location), pictures.downloads)
    assertSame(decoded, viewModel.rows.first().leaderPicture)
    assertNull(viewModel.rows.last().leaderPicture)
  }

  // The row keeps its initials, and the picture is tried again at the next change
  @Test
  fun aPictureThatFailsToDownloadLeavesTheRowWithoutItThenIsTriedAgain() = test {
    val location = pictures.upload(LENA, Uri.parse("content://lena")).getOrThrow()
    profile(LENA, LENA_NAME, location)
    pictures.failure = IOException("Offline")
    val viewModel = watched()
    val id = approvedBy(LENA)
    say(id, LENA, "Hi")
    assertEquals(ChatStatus.LOADED, viewModel.uiState.value.status)
    assertNull(viewModel.rows.single().leaderPicture)

    pictures.failure = null
    say(id, LENA, "Hi again")

    assertSame(decoded, viewModel.rows.single().leaderPicture)
  }

  // The app's own decoder, not the test's: real image bytes come out as the row's picture
  @Test
  fun theDownloadedPictureIsDecodedByDefault() = test {
    val png = ByteArrayOutputStream()
    Bitmap.createBitmap(IMAGE_SIDE_PX, IMAGE_SIDE_PX, Bitmap.Config.ARGB_8888)
        .compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, png)
    val realPictures = FakeUserPictureRepository { png.toByteArray() }
    profile(LENA, LENA_NAME, realPictures.upload(LENA, Uri.parse("content://lena")).getOrThrow())
    val id = approvedBy(LENA)
    say(id, LENA, "Hi")
    val viewModel =
        VenueMessagesViewModel(
            FakeAuthRepository(VENUE_ID),
            chats,
            reservations,
            quests,
            reservations.party,
            users,
            realPictures,
            now,
        )
    backgroundScope.launch { viewModel.uiState.collect {} }

    // The decoder runs off the main thread, so this waits in real time, not the test's
    val picture =
        withContext(Dispatchers.Default) {
          withTimeout(DECODE_TIMEOUT_MS) {
            viewModel.uiState.map { it.rows.singleOrNull()?.leaderPicture }.filterNotNull().first()
          }
        }

    assertNotNull(picture)
  }

  // A profile is only a name and a picture: it must not take the whole list down
  @Test
  fun aProfileThatCantBeReadOnlyLeavesTheLeaderUnnamed() = test {
    val id = approvedBy(LENA, storedName = "Lena at booking")
    say(id, LENA, "Hi")
    val viewModel = watched(viewModel(userRepository = BrokenProfiles()))

    assertEquals(ChatStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(listOf("Lena at booking"), viewModel.rows.map { it.leaderName })
  }

  // The list is rebuilt when a chat appears, while the new party is still being read: until it is,
  // the row must not show with the leader missing
  @Test
  fun aNewChatNeverShowsBeforeItsLeaderIsKnown() = test {
    profile(LENA, LENA_NAME)
    profile(YUSUF, YUSUF_NAME)
    watched()
    approvedBy(LENA).also { say(it, LENA, "Hi") }
    states.clear()

    approvedBy(YUSUF, at = NOW + 1 * SECOND).also { say(it, YUSUF, "Hello") }

    val names = states.flatMap { state -> state.rows.map { it.leaderName } }
    assertTrue(names.toString(), names.isNotEmpty() && names.none { it == null })
  }

  @Test
  fun signedOutItFailsInsteadOfLoadingForever() = test {
    val viewModel = watched(viewModel(auth = FakeAuthRepository(null)))

    assertEquals(ChatStatus.FAILED, viewModel.uiState.value.status)
  }

  // Each of these listeners is needed to build the list: without one, none is shown
  @Test
  fun anyListenerThatFailsGivesAFailedList() = test {
    val broken = flow<Nothing> { throw IOException("Offline, and nothing cached") }
    val failing =
        mapOf(
            "chats" to viewModel(chatRepository = Breaking(chats, broken)),
            "reservations" to viewModel(reservationRepository = BrokenReservations(broken)),
            "quests" to viewModel(questRepository = BrokenQuests(broken)),
            "parties" to viewModel(partyRepository = BrokenParties(broken)),
        )
    approvedBy(LENA).also { say(it, LENA, "Hi") }

    failing.forEach { (listener, viewModel) ->
      val job = backgroundScope.launch { viewModel.uiState.collect {} }
      assertEquals(listener, ChatStatus.FAILED, viewModel.uiState.value.status)
      assertEquals(listener, emptyList<VenueMessageRow>(), viewModel.rows)
      job.cancel()
    }
  }

  @Test
  fun aFailureOffersARetryThatShowsLoadingThenTheChats() = test {
    val id = approvedBy(LENA).also { say(it, LENA, "Hi") }
    val gate = CompletableDeferred<Unit>()
    val breaking = Breaking(chats, flow<Nothing> { throw IOException("Offline") }, gate)
    val viewModel = watched(viewModel(chatRepository = breaking))
    assertEquals(ChatStatus.FAILED, viewModel.uiState.value.status)

    // The retry listens again, and loads until the chats answer
    breaking.broken = null
    viewModel.retry()
    assertEquals(ChatStatus.LOADING, viewModel.uiState.value.status)
    gate.complete(Unit)

    assertEquals(ChatStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(listOf(id), viewModel.rows.map { it.reservationId })
  }

  /** [delegate], whose open chats fail with [broken] if set, and then wait for [gate]. */
  private class Breaking(
      private val delegate: ReservationChatRepository,
      var broken: Flow<Nothing>?,
      private val gate: CompletableDeferred<Unit> = CompletableDeferred(Unit),
  ) : ReservationChatRepository by delegate {
    override fun observeOpenChatsOf(venueId: String): Flow<List<ReservationChatSummary>> = flow {
      broken?.collect {}
      gate.await()
      delegate.observeOpenChatsOf(venueId).collect { emit(it) }
    }
  }

  private inner class BrokenReservations(private val broken: Flow<Nothing>) :
      ReservationRepository by reservations {
    override fun observeForVenue(venueId: String): Flow<List<Reservation>> = broken
  }

  private inner class BrokenQuests(private val broken: Flow<Nothing>) : QuestRepository by quests {
    override fun observeQuestsByVenue(venueId: String): Flow<List<Quest>> = broken
  }

  private inner class BrokenParties(private val broken: Flow<Nothing>) :
      PartyRepository by reservations.party {
    override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = broken
  }

  /** The test's profiles, none of which can be read. */
  private inner class BrokenProfiles : UserRepository by users {
    override fun observeUser(uid: String): Flow<User?> = flow { throw IOException("Refused") }
  }

  private companion object {
    const val FOX = "fox"
    const val FOX_TITLE = "Find the hidden fox"
    const val BRUNCH = "brunch"
    const val BRUNCH_TITLE = "Brunch for six"
    const val YUSUF = "yusuf"
    const val YUSUF_NAME = "Yusuf S."
    const val OTHER_EXPLORER = "nora"
    const val DECODE_TIMEOUT_MS = 5_000L

    /** The picture the default decoder is given: the smallest image, at full quality. */
    const val IMAGE_SIDE_PX = 2
    const val PNG_QUALITY = 100

    /** The gap between the events of a test, so that they have an order. */
    const val SECOND = 1_000L
    const val OTHER_VENUE = "other-venue"
  }
}
