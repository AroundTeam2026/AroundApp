// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyChatsViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  /** The chats' clock, and the time the ViewModel is told it is. */
  private var clock = START
  private val now = MutableStateFlow(START)
  private val chats = FakeDirectChatRepository { clock }
  private val users = FakeUserRepository()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** A ViewModel on [repository], collected for the rest of the test as the screen does. */
  private fun TestScope.watched(repository: DirectChatRepository = chats): MyChatsViewModel {
    val viewModel = MyChatsViewModel(ME, repository, users, now)
    backgroundScope.launch { viewModel.uiState.collect {} }
    return viewModel
  }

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
    assertEquals(MyChatsUiState(MyChatsStatus.LOADED, emptyList(), START), viewModel.uiState.value)

    profile(SAM, "Sam", PICTURE)
    profile(LEA, "Léa")
    val older = chatWith(SAM, at = START)
    val newer = chatWith(LEA, at = START + 10_000)
    runCurrent()

    val day = CHAT_DURATION.inWholeMilliseconds
    assertEquals(
        listOf(
            MyChatRow(newer, LEA, "Léa", null, START + 10_000 + day),
            MyChatRow(older, SAM, "Sam", PICTURE, START + day),
        ),
        viewModel.rows,
    )
  }

  // #736: a new chat, a rename and a message show, and a closed chat leaves, without reopening
  @Test
  fun theListFollowsChatsProfilesMessagesAndTime() = test {
    profile(SAM, "Sam")
    val closing = chatWith(SAM, at = START)
    val viewModel = watched()
    runCurrent()

    users.updateProfile(SAM, "Samuel", null)
    val staying = chatWith(LEA, at = START + 60_000)
    chats.send(staying, LEA, "Want to find the fox?").getOrThrow()
    chats.send(staying, ME, "Let's go").getOrThrow()
    runCurrent()
    assertEquals(listOf(staying, closing), viewModel.rows.map { it.chatId })
    assertEquals(listOf("Let's go", null), viewModel.rows.map { it.lastMessage })
    assertEquals("Samuel", viewModel.rows.last().otherName)

    now.value = START + CHAT_DURATION.inWholeMilliseconds
    runCurrent()
    assertEquals(listOf(staying), viewModel.rows.map { it.chatId })
    assertEquals(now.value, viewModel.uiState.value.now)
  }

  @Test
  fun anExplorerWithoutAProfileOrWithABlankNameHasNoName() = test {
    profile(LEA, "  ")
    chatWith(SAM)
    chatWith(LEA, at = START + 1_000)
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

  // #581's bug: coming back to the screen must not flash the spinner over the list it had
  @Test
  fun comingBackToTheScreenKeepsTheListWhileListeningAgain() = test {
    chatWith(SAM)
    val viewModel = MyChatsViewModel(ME, chats, users, now)
    backgroundScope.launch { viewModel.uiState.collect {} }.also { runCurrent() }.cancel()
    advanceTimeBy(10_000)

    val seen = mutableListOf<MyChatsStatus>()
    backgroundScope.launch { viewModel.uiState.collect { seen += it.status } }
    runCurrent()

    assertTrue(seen.toString(), MyChatsStatus.LOADING !in seen)
    assertEquals(listOf(SAM), viewModel.rows.map { it.otherUid })
  }

  @Test
  fun theDefaultClockGivesTheTimeAgainEveryMinute() = test {
    var time = START
    val ticks = mutableListOf<Long>()
    backgroundScope.launch { MyChatsViewModel.everyMinute { time }.collect { ticks += it } }
    runCurrent()

    time = START + 1
    advanceTimeBy(60_000)
    runCurrent()

    assertEquals(listOf(START, START + 1), ticks)
  }

  /** [delegate], whose open chats fail while [broken] and never answer while [hold]. */
  private class Breaking(private val delegate: DirectChatRepository) :
      DirectChatRepository by delegate {
    var broken = true
    var hold = false

    override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
        when {
          broken -> flow { throw IOException("Offline, and nothing cached") }
          hold -> flow { awaitCancellation() }
          else -> delegate.observeOpenChatsOf(uid)
        }
  }

  private companion object {
    const val ME = "me"
    const val SAM = "sam"
    const val LEA = "lea"
    const val PICTURE = "https://example.com/sam.jpg"
    const val START = 1_800_000_000_000L
  }
}
