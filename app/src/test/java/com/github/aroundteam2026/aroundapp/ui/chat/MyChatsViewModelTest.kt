// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.ME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.ui.everyMinute
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

// Robolectric for the decoded pictures, which are Android bitmaps
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class)
class MyChatsViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  /** The chats' clock, and the time the ViewModel is told it is. */
  private var clock = NOW
  private val now = MutableStateFlow(NOW)
  private val chats = FakeDirectChatRepository { clock }
  private val users = FakeUserRepository()
  private val pictures = FakeUserPictureRepository { byteArrayOf(1) }
  private val decoded = ImageBitmap(2, 2)

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** A ViewModel on [repository], collected for the rest of the test as the screen does. */
  private fun TestScope.watched(
      repository: DirectChatRepository = chats,
      profiles: UserRepository = users,
  ): MyChatsViewModel {
    val viewModel = viewModel(repository, profiles)
    backgroundScope.launch { viewModel.uiState.collect {} }
    return viewModel
  }

  private fun viewModel(
      repository: DirectChatRepository = chats,
      profiles: UserRepository = users,
  ) = MyChatsViewModel(ME, repository, profiles, pictures, now, decodePicture = { decoded })

  private val MyChatsViewModel.rows
    get() = uiState.value.rows

  private suspend fun profile(uid: String, name: String, picture: String? = null) {
    users.createUser(User(uid, name, Role.EXPLORER, createdAt = 0L, pictureUrl = picture))
  }

  /** Starts my chat with [other] at the clock's time [at]; returns its id. */
  private suspend fun chatWith(other: String, at: Long = clock): String {
    clock = at
    return chats.startChat(ME, other).getOrThrow()
  }

  @Test
  fun itLoadsThenListsMyOpenChatsNewestFirstWithTheOtherExplorer() = test {
    val viewModel = watched()
    assertEquals(MyChatsStatus.LOADING, viewModel.uiState.value.status)
    runCurrent()
    assertEquals(MyChatsUiState(MyChatsStatus.LOADED, emptyList(), NOW), viewModel.uiState.value)

    profile(SAM, "Sam", PICTURE)
    profile(LENA, LENA_NAME)
    val older = chatWith(SAM, at = NOW)
    val newer = chatWith(LENA, at = NOW + 10_000)
    runCurrent()

    val day = CHAT_DURATION.inWholeMilliseconds
    assertEquals(
        listOf(
            MyChatRow(newer, LENA, LENA_NAME, null, NOW + 10_000 + day),
            MyChatRow(older, SAM, "Sam", PICTURE, NOW + day),
        ),
        viewModel.rows,
    )
  }

  // #736: a new chat, a rename and a message show, and a closed chat leaves, without reopening
  @Test
  fun theListFollowsChatsProfilesMessagesAndTime() = test {
    profile(SAM, "Sam")
    val closing = chatWith(SAM, at = NOW)
    val viewModel = watched()
    runCurrent()

    users.updateProfile(SAM, "Samuel", null)
    val staying = chatWith(LENA, at = NOW + 60_000)
    chats.send(staying, LENA, "Want to find the fox?").getOrThrow()
    chats.send(staying, ME, "Let's go").getOrThrow()
    runCurrent()
    assertEquals(listOf(staying, closing), viewModel.rows.map { it.chatId })
    assertEquals(listOf("Let's go", null), viewModel.rows.map { it.lastMessage })
    assertEquals("Samuel", viewModel.rows.last().otherName)

    now.value = NOW + CHAT_DURATION.inWholeMilliseconds
    runCurrent()
    assertEquals(listOf(staying), viewModel.rows.map { it.chatId })
    assertEquals(now.value, viewModel.uiState.value.now)
  }

  @Test
  fun anExplorerWithoutAProfileOrWithABlankNameHasNoName() = test {
    profile(LENA, "  ")
    chatWith(SAM)
    chatWith(LENA, at = NOW + 1_000)
    val viewModel = watched()
    runCurrent()

    viewModel.rows.forEach { assertNull(it.otherUid, it.otherName) }
  }

  @Test
  fun aFailureOffersARetryThatShowsLoadingThenTheChats() = test {
    chatWith(SAM)
    val breaking = Breaking(chats)
    val viewModel = watched(breaking)
    runCurrent()
    assertEquals(MyChatsStatus.FAILED, viewModel.uiState.value.status)

    breaking.broken = false
    breaking.hold = true
    viewModel.retry()
    runCurrent()
    assertEquals(MyChatsStatus.LOADING, viewModel.uiState.value.status)

    breaking.hold = false
    viewModel.retry()
    runCurrent()
    assertEquals(listOf(SAM), viewModel.rows.map { it.otherUid })
  }

  // #581's bug: coming back to the screen must not flash the spinner over the list it had, even
  // after a retry, which must not count again then
  @Test
  fun comingBackToTheScreenEvenAfterARetryKeepsTheListWhileListeningAgain() = test {
    chatWith(SAM)
    val breaking = Breaking(chats)
    val viewModel = viewModel(breaking)
    val first = backgroundScope.launch { viewModel.uiState.collect {} }
    runCurrent()
    breaking.broken = false
    viewModel.retry()
    runCurrent()
    assertEquals(MyChatsStatus.LOADED, viewModel.uiState.value.status)
    first.cancel()
    advanceTimeBy(10_000)

    val seen = mutableListOf<MyChatsStatus>()
    backgroundScope.launch { viewModel.uiState.collect { seen += it.status } }
    runCurrent()

    assertTrue(seen.toString(), MyChatsStatus.LOADING !in seen)
    assertEquals(listOf(SAM), viewModel.rows.map { it.otherUid })
  }

  // The rules refuse the messages of a chat the TTL just deleted: that row alone goes without
  @Test
  fun aRowWhoseProfileOrMessagesFailStillShowsWithTheOthers() = test {
    profile(SAM, "Sam")
    profile(LENA, LENA_NAME)
    val failing = chatWith(SAM, at = NOW)
    val fine = chatWith(LENA, at = NOW + 1_000)
    chats.send(fine, LENA, "Hi!").getOrThrow()
    val viewModel = watched(Breaking(chats, false, setOf(failing)), BrokenProfiles(SAM))
    runCurrent()

    assertEquals(MyChatsStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(
        listOf(Triple(fine, LENA_NAME, "Hi!"), Triple(failing, null, null)),
        viewModel.rows.map { Triple(it.chatId, it.otherName, it.lastMessage) },
    )
  }

  @Test
  fun theOtherExplorersPictureIsDownloadedOnceAndShared() = test {
    val location = pictures.upload(SAM, Uri.parse("content://sam")).getOrThrow()
    profile(SAM, "Sam", location)
    chatWith(SAM)
    val viewModel = watched()
    runCurrent()
    now.value = NOW + 60_000
    runCurrent()

    assertSame(decoded, viewModel.pictures.value[location])
    assertEquals(listOf(location), pictures.downloads)
  }

  @Test
  fun anExplorerWithoutAPictureDownloadsNothing() = test {
    profile(LENA, LENA_NAME)
    chatWith(LENA)
    val viewModel = watched()
    runCurrent()

    assertEquals(listOf(LENA_NAME), viewModel.rows.map { it.otherName })
    assertEquals(emptyMap<String, ImageBitmap>(), viewModel.pictures.value)
    assertEquals(emptyList<String>(), pictures.downloads)
  }

  // The row stays without its picture, which is tried again once the list next changes
  @Test
  fun aPictureThatFailsToDownloadIsLeftOutThenTriedAgain() = test {
    val location = pictures.upload(SAM, Uri.parse("content://sam")).getOrThrow()
    profile(SAM, "Sam", location)
    chatWith(SAM)
    pictures.failure = IOException("Offline")
    val viewModel = watched()
    runCurrent()

    assertEquals(listOf(location), viewModel.rows.map { it.otherPictureUrl })
    assertNull(viewModel.pictures.value[location])

    pictures.failure = null
    now.value = NOW + 60_000
    runCurrent()
    assertSame(decoded, viewModel.pictures.value[location])
  }

  @Test
  fun theDefaultClockGivesTheTimeAgainEveryMinute() = test {
    var time = NOW
    val ticks = mutableListOf<Long>()
    backgroundScope.launch { everyMinute { time }.collect { ticks += it } }
    runCurrent()

    time = NOW + 1
    advanceTimeBy(60_000)
    runCurrent()

    assertEquals(listOf(NOW, NOW + 1), ticks)
  }

  /**
   * [delegate], whose open chats fail while [broken] and never answer while [hold], and the
   * messages of [brokenMessages] always fail.
   */
  private class Breaking(
      private val delegate: DirectChatRepository,
      var broken: Boolean = true,
      private val brokenMessages: Set<String> = emptySet(),
  ) : DirectChatRepository by delegate {
    var hold = false

    override fun observeMessages(chatId: String): Flow<List<ChatMessage>> =
        if (chatId in brokenMessages) flow { throw IOException("Refused") }
        else delegate.observeMessages(chatId)

    override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
        when {
          broken -> flow { throw IOException("Offline, and nothing cached") }
          hold -> flow { awaitCancellation() }
          else -> delegate.observeOpenChatsOf(uid)
        }
  }

  /** The test's profiles, whose profile of [broken] can't be read. */
  private inner class BrokenProfiles(private val broken: String) : UserRepository by users {
    override fun observeUser(uid: String): Flow<User?> =
        if (uid == broken) flow { throw IOException("Refused") } else users.observeUser(uid)
  }

  private companion object {
    const val SAM = "sam"
    const val PICTURE = "https://example.com/sam.jpg"
  }
}
