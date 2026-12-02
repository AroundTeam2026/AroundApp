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

  private fun viewModel(repository: DirectChatRepository = chats) =
      MyChatsViewModel(ME, repository, users, now)

  /** Collects [MyChatsViewModel.uiState] for the rest of the test, as the screen does. */
  private fun TestScope.watch(viewModel: MyChatsViewModel): MyChatsViewModel {
    backgroundScope.launch { viewModel.uiState.collect {} }
    runCurrent()
    return viewModel
  }

  private suspend fun profile(uid: String, name: String, picture: String? = null) {
    users.createUser(User(uid, name, Role.EXPLORER, createdAt = 0L, pictureUrl = picture))
  }

  /** Starts my chat with [other] at the clock's time [at]; returns its id. */
  private suspend fun chatWith(other: String, at: Long = clock): String {
    clock = at
    return chats.startChat(ME, other).getOrThrow()
  }

  @Test
  fun startsLoading() = test {
    assertEquals(MyChatsStatus.LOADING, viewModel().uiState.value.status)
  }

  @Test
  fun listsMyOpenChatsNewestFirstWithTheOtherExplorer() = test {
    profile(SAM, "Sam", "https://example.com/sam.jpg")
    profile(LEA, "Léa")
    val older = chatWith(SAM, at = START)
    val newer = chatWith(LEA, at = START + 10_000)

    val state = watch(viewModel()).uiState.value

    assertEquals(MyChatsStatus.LOADED, state.status)
    assertEquals(
        listOf(
            MyChatRow(newer, LEA, "Léa", null, START + 10_000 + CHAT_DURATION.inWholeMilliseconds),
            MyChatRow(
                older,
                SAM,
                "Sam",
                "https://example.com/sam.jpg",
                START + CHAT_DURATION.inWholeMilliseconds,
            ),
        ),
        state.rows,
    )
  }

  @Test
  fun withNoOpenChatItIsLoadedAndEmpty() = test {
    val state = watch(viewModel()).uiState.value

    assertEquals(MyChatsStatus.LOADED, state.status)
    assertTrue(state.rows.isEmpty())
  }

  // #736: "Closed chats disappear from it without reopening the screen"
  @Test
  fun aChatLeavesTheListOnceItHasClosed() = test {
    val closing = chatWith(SAM, at = START)
    val staying = chatWith(LEA, at = START + 60_000)
    val viewModel = watch(viewModel())
    assertEquals(listOf(staying, closing), viewModel.uiState.value.rows.map { it.chatId })

    now.value = START + CHAT_DURATION.inWholeMilliseconds
    runCurrent()

    assertEquals(listOf(staying), viewModel.uiState.value.rows.map { it.chatId })
    assertEquals(START + CHAT_DURATION.inWholeMilliseconds, viewModel.uiState.value.now)
  }

  @Test
  fun aNewChatAndARenamedExplorerShowWithoutReopening() = test {
    profile(SAM, "Sam")
    chatWith(SAM)
    val viewModel = watch(viewModel())

    users.updateProfile(SAM, "Samuel", null)
    chatWith(LEA, at = START + 1_000)
    runCurrent()

    assertEquals(listOf(LEA, SAM), viewModel.uiState.value.rows.map { it.otherUid })
    assertEquals("Samuel", viewModel.uiState.value.rows.last().otherName)
  }

  // The FF.1 frames show the newest message under the name
  @Test
  fun aRowShowsItsNewestMessageAndFollowsNewOnes() = test {
    val chat = chatWith(SAM)
    val viewModel = watch(viewModel())
    assertNull(viewModel.uiState.value.rows.single().lastMessage)

    chats.send(chat, SAM, "Want to find the fox?").getOrThrow()
    chats.send(chat, ME, "Let's go").getOrThrow()
    runCurrent()

    assertEquals("Let's go", viewModel.uiState.value.rows.single().lastMessage)
  }

  @Test
  fun anExplorerWithoutAProfileOrAWithABlankNameHasNoName() = test {
    profile(LEA, "  ")
    chatWith(SAM)
    chatWith(LEA, at = START + 1_000)

    val rows = watch(viewModel()).uiState.value.rows

    rows.forEach { assertNull(it.otherUid, it.otherName) }
  }

  @Test
  fun failingToReadTheChatsOffersARetryThatLoadsThemAgain() = test {
    chatWith(SAM)
    val breaking = Breaking(chats)
    val viewModel = watch(viewModel(breaking))
    assertEquals(MyChatsStatus.FAILED, viewModel.uiState.value.status)

    breaking.broken = false
    viewModel.retry()
    runCurrent()

    assertEquals(MyChatsStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(listOf(SAM), viewModel.uiState.value.rows.map { it.otherUid })
  }

  @Test
  fun aRetryShowsLoadingUntilTheChatsArrive() = test {
    val breaking = Breaking(chats)
    val viewModel = watch(viewModel(breaking))
    breaking.broken = false
    breaking.hold = true

    viewModel.retry()
    runCurrent()

    assertEquals(MyChatsStatus.LOADING, viewModel.uiState.value.status)
  }

  // #581's bug: coming back to the screen must not flash the spinner over the list it had
  @Test
  fun comingBackToTheScreenKeepsTheListWhileListeningAgain() = test {
    chatWith(SAM)
    val viewModel = viewModel()
    val first = backgroundScope.launch { viewModel.uiState.collect {} }
    runCurrent()
    first.cancel()
    advanceTimeBy(10_000)
    runCurrent()

    val seen = mutableListOf<MyChatsStatus>()
    backgroundScope.launch { viewModel.uiState.collect { seen += it.status } }
    runCurrent()

    assertTrue(seen.toString(), MyChatsStatus.LOADING !in seen)
    assertEquals(listOf(SAM), viewModel.uiState.value.rows.map { it.otherUid })
  }

  /**
   * [delegate], whose open chats fail while [broken] and, while [hold], never answer: a listener
   * that couldn't reach the server.
   */
  private class Breaking(private val delegate: DirectChatRepository) :
      DirectChatRepository by delegate {
    var broken = true
    var hold = false

    override fun observeOpenChatsOf(uid: String): Flow<List<DirectChat>> =
        if (broken) flow { throw IOException("Offline, and nothing cached") }
        else if (hold) flow { kotlinx.coroutines.awaitCancellation() }
        else delegate.observeOpenChatsOf(uid)
  }

  private companion object {
    const val ME = "me"
    const val SAM = "sam"
    const val LEA = "lea"
    const val START = 1_800_000_000_000L
  }
}
