// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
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

/** The chat as the signed-in explorer, Alice, sees it with Bob. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatViewModelTest {
  private val dispatcher = UnconfinedTestDispatcher()
  private val clock = { START + dispatcher.scheduler.currentTime }
  private val chats = FakeDirectChatRepository(now = clock)
  private val users = FakeUserRepository()
  private val auth = FakeAuthRepository(ALICE)
  private val pictures = FakeUserPictureRepository { PICTURE_BYTES }
  private val decoded = ImageBitmap(2, 2)
  private val chatId = runSuspending { chats.startChat(ALICE, BOB).getOrThrow() }

  private fun viewModel(
      repository: DirectChatRepository = chats,
      id: String = chatId,
  ): ChatViewModel =
      ChatViewModel(id, auth, repository, users, pictures, clock, decode = { decoded })

  private val state
    get() = viewModel.uiState.value

  private val viewModel by lazy { viewModel() }

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** Keeps [chat]'s state collected, as the screen does. */
  private fun TestScope.watch(chat: ChatViewModel = viewModel) {
    backgroundScope.launch { chat.uiState.collect {} }
  }

  private suspend fun createBob(pictureUrl: String? = null) {
    users.createUser(User(BOB, "Bob M.", Role.EXPLORER, 0L, pictureUrl)).getOrThrow()
  }

  private fun typeAndSend(text: String) {
    viewModel.setInput(text)
    viewModel.send()
  }

  @Test
  fun showsTheMessagesOldestFirstAndMarksTheUsersOwn() = test {
    chats.send(chatId, BOB, "Hi Alice").getOrThrow()
    advanceTimeBy(1_000)
    chats.send(chatId, ALICE, "Hey Bob").getOrThrow()
    watch()

    assertEquals(ChatStatus.LOADED, state.status)
    assertEquals(listOf("Hi Alice", "Hey Bob"), state.messages.map { it.text })
    assertEquals(listOf(false, true), state.messages.map { it.mine })
  }

  @Test
  fun showsTheOtherExplorersNameAndPicture() = test {
    createBob(pictures.upload(BOB, Uri.parse("content://bob")).getOrThrow())
    watch()

    assertEquals("Bob M.", state.otherName)
    assertSame(decoded, state.otherPicture)
  }

  @Test
  fun aPictureThatFailsToDownload_leavesOnlyThePictureOut() = test {
    val location = pictures.upload(BOB, Uri.parse("content://bob")).getOrThrow()
    createBob(location)
    pictures.failure = IOException("offline")
    watch()

    assertEquals("Bob M.", state.otherName)
    assertNull(state.otherPicture)
  }

  @Test
  fun aMissingProfile_leavesTheNameOut() = test {
    watch()

    assertEquals(ChatStatus.LOADED, state.status)
    assertNull(state.otherName)
  }

  @Test
  fun timeLeft_isRefreshedEveryMinute() = test {
    watch()
    assertEquals(CHAT_DURATION, state.timeLeft)

    advanceTimeBy(1.minutes)
    runCurrent()

    assertEquals(CHAT_DURATION - 1.minutes, state.timeLeft)
    assertFalse(state.closed)
  }

  @Test
  fun closesAt_isTheChatsAndStaysOnceItHasClosed() = test {
    watch()
    val closesAt = START + CHAT_DURATION.inWholeMilliseconds
    assertEquals(closesAt, state.closesAt)

    advanceTimeBy(CHAT_DURATION)
    runCurrent()

    assertTrue(state.closed)
    assertEquals(closesAt, state.closesAt)
  }

  @Test
  fun onceClosesAtPasses_theChatIsReadOnlyWithoutReopeningTheScreen() = test {
    watch()
    viewModel.setInput("Still there?")

    advanceTimeBy(CHAT_DURATION)
    runCurrent()
    viewModel.send()

    assertTrue(state.closed)
    assertFalse(state.sendFailed)
    assertEquals(Duration.ZERO, state.timeLeft)
    assertFalse(state.canSend)
    assertEquals("Still there?", state.input)
    assertEquals(emptyList<ChatMessageItem>(), state.messages)
  }

  @Test
  fun openedPartwayThroughAMinute_theChatClosesExactlyAtClosesAt() = test {
    advanceTimeBy(HALF_A_MINUTE)
    watch()
    assertEquals(CHAT_DURATION - HALF_A_MINUTE, state.timeLeft)

    // Every tick falls half a minute off closesAt, so only the last, shorter wait reaches it
    advanceTimeBy(CHAT_DURATION - HALF_A_MINUTE)
    runCurrent()

    assertTrue(state.closed)
  }

  @Test
  fun aChatThatNoLongerExists_showsAsClosed() = test {
    val deleted = viewModel(id = "alice_carol")
    watch(deleted)

    assertEquals(ChatStatus.LOADED, deleted.uiState.value.status)
    assertTrue(deleted.uiState.value.closed)
    assertNull(deleted.uiState.value.closesAt)
  }

  @Test
  fun aChatThatNoLongerExists_stillShowsTheOtherExplorersNameAndPicture() = test {
    val location = pictures.upload(CAROL, Uri.parse("content://carol")).getOrThrow()
    users.createUser(User(CAROL, "Carol D.", Role.EXPLORER, 0L, location)).getOrThrow()
    val deleted = viewModel(id = "alice_carol")
    watch(deleted)

    assertEquals("Carol D.", deleted.uiState.value.otherName)
    assertSame(decoded, deleted.uiState.value.otherPicture)
    assertTrue(deleted.uiState.value.closed)
  }

  @Test
  fun send_sendsTheTrimmedTextAndClearsTheInput() = test {
    watch()
    viewModel.setInput("  Coffee?  ")
    assertTrue(state.canSend)

    viewModel.send()

    assertEquals("", state.input)
    assertEquals(listOf("Coffee?"), chats.observeMessages(chatId).first().map { it.text })
    assertEquals(listOf(true), state.messages.map { it.mine })
  }

  @Test
  fun send_ofABlankOrTooLongText_sendsNothing() = test {
    watch()
    typeAndSend(" \n ")
    assertFalse(state.canSend)
    typeAndSend("a".repeat(MAX_MESSAGE_LENGTH + 1))
    assertFalse(state.canSend)

    assertEquals(emptyList<ChatMessageItem>(), state.messages)
    assertEquals("a".repeat(MAX_MESSAGE_LENGTH + 1), state.input)
  }

  @Test
  fun send_offline_showsTheMessageAsWaitingUntilTheServerHasIt() = test {
    watch()
    chats.offline = true

    typeAndSend("On my way")
    assertEquals(listOf(true), state.messages.map { it.pending })
    assertFalse(state.sendFailed)

    chats.offline = false
    assertEquals(listOf(false), state.messages.map { it.pending })
  }

  @Test
  fun aFailedSend_keepsTheTextAndShowsAnErrorUntilSentAgain() = test {
    watch()
    chats.forcedFailure = IOException("backend down")

    typeAndSend("Coffee?")
    assertTrue(state.sendFailed)
    assertEquals("Coffee?", state.input)

    chats.forcedFailure = null
    viewModel.send()
    assertFalse(state.sendFailed)
    assertEquals("", state.input)
    assertEquals(listOf("Coffee?"), state.messages.map { it.text })
  }

  @Test
  fun clearSendError_hidesTheError() = test {
    watch()
    chats.forcedFailure = IOException("backend down")
    typeAndSend("Coffee?")

    viewModel.clearSendError()

    assertFalse(state.sendFailed)
    assertEquals("Coffee?", state.input)
  }

  @Test
  fun untilTheChatIsRead_theStateIsLoadingAndNothingIsSent() = test {
    val loading = viewModel(NeverAnswering(chats))
    watch(loading)

    loading.setInput("Hi")
    loading.send()

    assertEquals(ChatStatus.LOADING, loading.uiState.value.status)
    assertFalse(loading.uiState.value.canSend)
    assertEquals("Hi", loading.uiState.value.input)
  }

  @Test
  fun aFailingListener_showsAnErrorUntilRetry() = test {
    val flaky = viewModel(FailingChats(chats, failures = 1))
    watch(flaky)
    assertEquals(ChatStatus.FAILED, flaky.uiState.value.status)

    flaky.retry()

    assertEquals(ChatStatus.LOADED, flaky.uiState.value.status)
    assertFalse(flaky.uiState.value.closed)
  }

  @Test
  fun retry_showsLoadingUntilTheListenerAnswers() = test {
    val flaky = viewModel(FailingChats(NeverAnswering(chats), failures = 1))
    watch(flaky)
    assertEquals(ChatStatus.FAILED, flaky.uiState.value.status)

    flaky.retry()

    assertEquals(ChatStatus.LOADING, flaky.uiState.value.status)
  }

  @Test
  fun retry_whileLoaded_doesNotListenAgain() = test {
    val counting = FailingChats(chats, failures = 0)
    val chat = viewModel(counting)
    watch(chat)

    chat.retry()

    assertEquals(1, counting.listens)
  }

  @Test
  fun aChatTheUserIsNotAMemberOf_fails() = test {
    val others = chats.startChat(BOB, CAROL).getOrThrow()
    val chat = viewModel(id = others)
    watch(chat)

    assertEquals(ChatStatus.FAILED, chat.uiState.value.status)
  }

  @Test
  fun signingOut_stopsShowingTheChatAndSendsNothing() = test {
    chats.send(chatId, BOB, "Hi Alice").getOrThrow()
    watch()
    viewModel.setInput("Bye")

    auth.signOut()
    viewModel.send()

    assertEquals(ChatStatus.FAILED, state.status)
    assertEquals(emptyList<ChatMessageItem>(), state.messages)
    assertEquals(listOf("Hi Alice"), chats.observeMessages(chatId).first().map { it.text })
  }

  // #915: a message that waited to send, refused once the phone is back online
  @Test
  fun aQueuedMessageRefusedAfterTheChatClosed_staysAsNotSent() = test {
    watch()
    chats.offline = true
    typeAndSend("Still there?")
    advanceTimeBy(CHAT_DURATION)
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
    typeAndSend("Hi Bob")
    chats.refusalOnReconnect = IllegalStateException("refused")

    chats.offline = false

    assertEquals(listOf(true), state.messages.map { it.notSent })
    assertEquals("Hi Bob", state.input)
    assertTrue(state.sendFailed)
  }

  @Test
  fun aRefusedMessage_keepsItsPlaceAmongTheOthers() = test {
    watch()
    chats.offline = true
    typeAndSend("First")
    chats.refusalOnReconnect = IllegalStateException("refused")
    chats.offline = false
    chats.refusalOnReconnect = null
    advanceTimeBy(1_000)
    chats.send(chatId, BOB, "Later").getOrThrow()

    assertEquals(listOf("First", "Later"), state.messages.map { it.text })
    assertEquals(listOf(true, false), state.messages.map { it.notSent })
  }

  @Test
  fun aRefusedMessage_doesNotReplaceTextTypedMeanwhile() = test {
    watch()
    chats.offline = true
    typeAndSend("Hi Bob")
    viewModel.setInput("Something new")
    chats.refusalOnReconnect = IllegalStateException("refused")

    chats.offline = false

    assertEquals("Something new", state.input)
    assertTrue(state.sendFailed)
  }

  @Test
  fun aQueuedMessageConfirmedLater_isNeverMarkedNotSent() = test {
    watch()
    chats.offline = true
    typeAndSend("Hi Bob")

    chats.offline = false

    assertEquals(listOf(false), state.messages.map { it.notSent })
    assertFalse(state.sendFailed)
  }

  /** [chats] whose first [failures] chat listeners fail, as if the backend stopped them. */
  private class FailingChats(
      private val chats: DirectChatRepository,
      private var failures: Int,
  ) : DirectChatRepository by chats {
    /** How many times the chat was listened to, failed listeners included. */
    var listens = 0
      private set

    override fun observeChat(chatId: String): Flow<DirectChat?> {
      listens++
      if (failures == 0) return chats.observeChat(chatId)
      failures--
      return flow { throw IOException("listener stopped") }
    }
  }

  /** [chats] whose chat listener never answers, as while the first read is on its way. */
  private class NeverAnswering(chats: DirectChatRepository) : DirectChatRepository by chats {
    override fun observeChat(chatId: String): Flow<DirectChat?> = flow { awaitCancellation() }
  }

  private companion object {
    const val START = 1_000_000L
    const val ALICE = "alice"
    const val BOB = "bob"
    const val CAROL = "carol"
    val PICTURE_BYTES = byteArrayOf(1, 2, 3)
    val HALF_A_MINUTE = 30.seconds

    /** Runs [block] to completion, for setting up the fake before a test starts. */
    fun <T> runSuspending(block: suspend () -> T): T = runBlocking { block() }
  }
}
