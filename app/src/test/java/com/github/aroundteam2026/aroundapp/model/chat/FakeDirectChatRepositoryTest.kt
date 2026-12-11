// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests [FakeDirectChatRepository] against the [DirectChatRepository] contract. */
class FakeDirectChatRepositoryTest {
  private var clock = START
  private val repository = FakeDirectChatRepository(now = { clock })

  private suspend fun startAliceAndBob() = repository.startChat(ALICE, BOB).getOrThrow()

  private suspend fun messages(chatId: String) = repository.observeMessages(chatId).first()

  @Test
  fun startChat_createsAChatOpenFor24Hours() =
      runBlocking<Unit> {
        val id = startAliceAndBob()

        assertEquals(
            DirectChat(id, listOf(ALICE, BOB), START, START + CHAT_DURATION.inWholeMilliseconds),
            repository.observeChat(id).first(),
        )
      }

  @Test
  fun startChat_whileOpen_returnsTheSameChatFromEitherExplorer() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        clock += 1_000

        assertEquals(id, repository.startChat(BOB, ALICE).getOrThrow())
        assertEquals(START, repository.observeChat(id).first()?.createdAt)
      }

  @Test
  fun startChat_onAClosedChat_reopensItWithoutTheOldMessages() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        repository.send(id, ALICE, "Coffee?").getOrThrow()
        clock = START + CHAT_DURATION.inWholeMilliseconds

        assertEquals(id, repository.startChat(BOB, ALICE).getOrThrow())
        assertEquals(clock, repository.observeChat(id).first()?.createdAt)
        assertEquals(emptyList<ChatMessage>(), messages(id))
      }

  @Test
  fun startChat_withYourself_fails() =
      runBlocking<Unit> {
        assertTrue(repository.startChat(ALICE, ALICE).exceptionOrNull() is IllegalArgumentException)
      }

  @Test
  fun startChat_offline_failsAndCreatesNothing() =
      runBlocking<Unit> {
        repository.offline = true

        assertTrue(repository.startChat(ALICE, BOB).isFailure)
        assertNull(repository.observeChat(directChatId(ALICE, BOB)).first())
      }

  @Test
  fun observeChat_ofAnUnknownChat_emitsNull() =
      runBlocking<Unit> { assertNull(repository.observeChat("nobody_there").first()) }

  @Test
  fun send_storesTheMessagesOldestFirst() =
      runBlocking<Unit> {
        val id = startAliceAndBob()

        assertEquals(WriteConfirmation.CONFIRMED, repository.send(id, ALICE, "Hi").getOrThrow())
        clock += 1_000
        repository.send(id, BOB, "Hey!").getOrThrow()

        assertEquals(
            listOf(
                ChatMessage("m0", ALICE, "Hi", START),
                ChatMessage("m1", BOB, "Hey!", START + 1_000),
            ),
            messages(id),
        )
      }

  @Test
  fun send_offline_isQueuedAndPendingUntilBackOnline() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        repository.offline = true

        assertEquals(WriteConfirmation.QUEUED, repository.send(id, ALICE, "Hi").getOrThrow())
        assertTrue(messages(id).single().pendingWrite)
        repository.offline = false
        assertFalse(messages(id).single().pendingWrite)
      }

  @Test
  fun send_offline_untilTheChatCloses_isRefusedOnReconnectAndRemoved() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        repository.offline = true
        var refusal: Throwable? = null
        repository.send(id, ALICE, "Hi", onRefusedLater = { refusal = it }).getOrThrow()
        clock = START + CHAT_DURATION.inWholeMilliseconds

        repository.offline = false

        assertTrue(refusal is IllegalStateException)
        assertEquals(emptyList<ChatMessage>(), messages(id))
      }

  @Test
  fun send_offline_withARefusalOnReconnect_isRefusedWithIt() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        repository.send(id, BOB, "Sent before").getOrThrow()
        repository.offline = true
        val refusals = mutableListOf<Throwable>()
        repository.send(id, ALICE, "Hi", onRefusedLater = { refusals += it }).getOrThrow()
        val cause = IllegalStateException("clock behind")
        repository.refusalOnReconnect = cause

        repository.offline = false

        assertEquals(listOf(cause), refusals)
        // A message the server already had stays
        assertEquals(listOf("Sent before"), messages(id).map { it.text })
      }

  @Test
  fun send_offline_confirmedOnReconnect_isNeverRefused() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        repository.offline = true
        var refused = false
        repository.send(id, ALICE, "Hi", onRefusedLater = { refused = true }).getOrThrow()

        repository.offline = false

        assertFalse(refused)
        assertEquals(listOf("Hi"), messages(id).map { it.text })
      }

  @Test
  fun send_onAClosedChat_fails() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        clock = START + CHAT_DURATION.inWholeMilliseconds

        assertTrue(
            repository.send(id, ALICE, "Still there?").exceptionOrNull() is IllegalStateException
        )
        assertEquals(emptyList<ChatMessage>(), messages(id))
      }

  @Test
  fun send_byANonMemberOrWithAnInvalidText_failsAndStoresNothing() =
      runBlocking<Unit> {
        val id = startAliceAndBob()

        assertTrue(repository.send(id, CAROL, "Hi").exceptionOrNull() is IllegalArgumentException)
        assertTrue(repository.send(id, ALICE, " ").exceptionOrNull() is IllegalArgumentException)
        assertTrue(
            repository.send(id, ALICE, "a".repeat(MAX_MESSAGE_LENGTH + 1)).exceptionOrNull()
                is IllegalArgumentException
        )
        assertEquals(emptyList<ChatMessage>(), messages(id))
      }

  @Test
  fun send_toAnUnknownChat_fails() =
      runBlocking<Unit> {
        assertTrue(
            repository.send("nobody_there", ALICE, "Hi").exceptionOrNull() is NoSuchElementException
        )
        assertEquals(emptyList<ChatMessage>(), messages("nobody_there"))
      }

  @Test
  fun forcedFailure_failsStartChatAndSendAndChangesNothing() =
      runBlocking<Unit> {
        val id = startAliceAndBob()
        val failure = IllegalStateException("backend down")
        repository.forcedFailure = failure

        assertEquals(failure, repository.startChat(ALICE, CAROL).exceptionOrNull())
        assertEquals(failure, repository.send(id, ALICE, "Hi").exceptionOrNull())
        assertEquals(listOf(id), repository.observeOpenChatsOf(ALICE).first().map { it.id })
        assertEquals(emptyList<ChatMessage>(), messages(id))
      }

  @Test
  fun observeOpenChatsOf_listsOnlyTheUsersOpenChatsNewestFirst() =
      runBlocking<Unit> {
        repository.startChat(ALICE, DAVE).getOrThrow()
        clock = START + CHAT_DURATION.inWholeMilliseconds
        val older = startAliceAndBob()
        clock += 1_000
        val newer = repository.startChat(CAROL, ALICE).getOrThrow()
        repository.startChat(BOB, CAROL).getOrThrow()

        assertEquals(
            listOf(newer, older),
            repository.observeOpenChatsOf(ALICE).first().map { it.id },
        )
      }

  private companion object {
    const val START = 1_000_000L
    const val ALICE = "alice"
    const val BOB = "bob"
    const val CAROL = "carol"
    const val DAVE = "dave"
  }
}
