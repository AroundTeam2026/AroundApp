// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.readBypassingRules
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.github.aroundteam2026.aroundapp.testing.writeBypassingRules
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
import com.google.firebase.firestore.Source
import java.util.Date
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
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
 * Tests [DirectChatRepositoryFirestore] on the Auth and Firestore emulators, so firestore.rules
 * apply. Two fresh explorers chat, each on their own client; a chat is closed by moving its
 * `closesAt` into the past, which the rules never allow.
 */
@RunWith(AndroidJUnit4::class)
class DirectChatRepositoryFirestoreTest {
  private lateinit var myDb: FirebaseFirestore
  private lateinit var me: String
  private lateinit var other: String
  private lateinit var mine: DirectChatRepositoryFirestore
  private lateinit var theirs: DirectChatRepositoryFirestore

  @Before
  fun setUp() = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) {
      me = signInNewUser(MY_APP, Role.EXPLORER)
      other = signInNewUser(OTHER_APP, Role.EXPLORER)
    }
    myDb = emulatorClient(MY_APP)
    mine = DirectChatRepositoryFirestore(myDb, confirmTimeoutMs = SHORT_TIMEOUT_MS)
    theirs = DirectChatRepositoryFirestore(emulatorClient(OTHER_APP))
  }

  @Test
  fun startChat_returnsTheOpenChatAndReopensAClosedOneEmpty() = withTimeoutBlocking {
    val id = directChatId(me, other)
    assertEquals(emptyList<ChatMessage>(), mine.observeMessages(id).first())
    assertTrue(mine.startChat(me, me).isFailure)

    assertEquals(id, mine.startChat(me, other).getOrThrow())
    val started = readBypassingRules("direct_chats/$id").toString()
    assertEquals(id, theirs.startChat(other, me).getOrThrow())
    assertEquals(started, readBypassingRules("direct_chats/$id").toString())

    // One observer lives through the reopening, as an open chat screen does
    val texts = Channel<List<String>>(Channel.UNLIMITED)
    val observer =
        launch(start = CoroutineStart.UNDISPATCHED) {
          mine.observeMessages(id).collect { texts.send(it.map(ChatMessage::text)) }
        }
    mine.send(id, me, "before").getOrThrow()
    texts.receiveAsFlow().first { it == listOf("before") }
    val opened = mine.observeChat(id).first()!!.closesAt
    close(id)
    assertEquals(id, theirs.startChat(other, me).getOrThrow())
    // Until the reopening reaches this client, send reads the old chat from its cache
    mine.observeChat(id).first { it != null && it.closesAt > opened }
    mine.send(id, me, "after").getOrThrow()
    texts.receiveAsFlow().first { it == listOf("after") }
    observer.cancel()
  }

  @Test
  fun observeMessages_emitsInOrderAsTheyArrive() = withTimeoutBlocking {
    val id = mine.startChat(me, other).getOrThrow()
    val texts =
        async(start = CoroutineStart.UNDISPATCHED) {
          theirs.observeMessages(id).map { it.map(ChatMessage::text) }.first { it.size == 2 }
        }

    assertEquals(WriteConfirmation.CONFIRMED, theirs.send(id, other, "a").getOrThrow())
    mine.send(id, me, "b").getOrThrow()

    assertEquals(listOf("a", "b"), texts.await())
  }

  @Test
  fun send_offline_isQueuedAndPendingUntilTheServerHasIt() = withTimeoutBlocking {
    val id = mine.startChat(me, other).getOrThrow()
    // The open chat screen keeps listening, so the chat stays in the offline cache
    val pending =
        async(start = CoroutineStart.UNDISPATCHED) {
          mine.observeMessages(id).first { it.singleOrNull()?.pendingWrite == true }
        }
    mine.observeChat(id).first { it != null }
    myDb.disableNetwork().await()
    try {
      assertEquals(WriteConfirmation.QUEUED, mine.send(id, me, "offline").getOrThrow())
      pending.await()
    } finally {
      myDb.enableNetwork().await()
    }
    mine.observeMessages(id).first { it.singleOrNull()?.pendingWrite == false }
  }

  // #915: a queued message the rules refuse on reconnecting, as its chat closed meanwhile, must
  // reach the caller, which was told it would be sent
  @Test
  fun send_offline_untilTheChatCloses_reportsTheRefusal() = withTimeoutBlocking {
    val id = mine.startChat(me, other).getOrThrow()
    val pending =
        async(start = CoroutineStart.UNDISPATCHED) {
          mine.observeMessages(id).first { it.singleOrNull()?.pendingWrite == true }
        }
    mine.observeChat(id).first { it != null }
    val refusal = CompletableDeferred<Throwable>()
    myDb.disableNetwork().await()
    try {
      val sent = mine.send(id, me, "too late", onRefusedLater = { refusal.complete(it) })
      assertEquals(WriteConfirmation.QUEUED, sent.getOrThrow())
      pending.await()
      // The chat closes on the server while the phone is offline
      close(id)
    } finally {
      myDb.enableNetwork().await()
    }

    val error = refusal.await()
    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as? FirebaseFirestoreException)?.code,
    )
  }

  @Test
  fun send_failsOnInvalidTextStrangerMissingOrClosedChat() = withTimeoutBlocking {
    val id = mine.startChat(me, other).getOrThrow()

    assertTrue(mine.send(id, me, " ").exceptionOrNull() is IllegalArgumentException)
    assertTrue(mine.send(id, "stranger", "hi").exceptionOrNull() is IllegalArgumentException)
    assertTrue(mine.send("${me}_none", me, "hi").exceptionOrNull() is NoSuchElementException)
    close(id)
    assertTrue(mine.send(id, me, "hi").exceptionOrNull() is IllegalStateException)
  }

  @Test
  fun startChatAndSend_phoneAhead_keepAChatTheServerHasOpen() = withTimeoutBlocking {
    val id = directChatId(me, other)
    // Open 2 more minutes by the server's clock, closed by a phone 3 minutes ahead
    writeBypassingRules("direct_chats/$id", chat(listOf(me, other).sorted(), inMinutes(2)))
    val started = readBypassingRules("direct_chats/$id").toString()
    val ahead =
        DirectChatRepositoryFirestore(myDb, now = { System.currentTimeMillis() + 3 * MINUTE })

    assertEquals(id, ahead.startChat(me, other).getOrThrow())
    assertEquals(started, readBypassingRules("direct_chats/$id").toString())
    assertEquals(WriteConfirmation.CONFIRMED, ahead.send(id, me, "still open").getOrThrow())
  }

  @Test
  fun startChatAndSend_phoneBehind_reopenAChatTheServerHasClosed() = withTimeoutBlocking {
    val id = directChatId(me, other)
    // Closed 2 minutes ago by the server's clock, open by a phone 3 minutes behind
    val closesAt = inMinutes(-2)
    writeBypassingRules("direct_chats/$id", chat(listOf(me, other).sorted(), closesAt))
    val behind =
        DirectChatRepositoryFirestore(myDb, now = { System.currentTimeMillis() - 3 * MINUTE })

    assertTrue(behind.send(id, me, "too late").exceptionOrNull() is IllegalStateException)
    assertEquals(id, behind.startChat(me, other).getOrThrow())
    behind.observeChat(id).first { it != null && it.closesAt > closesAt.toDate().time }
    assertEquals(WriteConfirmation.CONFIRMED, behind.send(id, me, "reopened").getOrThrow())
  }

  @Test
  fun startChat_phoneFarAhead_failsToReopenAChatClosedLongAgo() = withTimeoutBlocking {
    val id = directChatId(me, other)
    writeBypassingRules("direct_chats/$id", chat(listOf(me, other).sorted(), PAST))
    // Its new closesAt is 10 minutes off, more than the 5 the rules allow
    val farAhead =
        DirectChatRepositoryFirestore(myDb, now = { System.currentTimeMillis() + 10 * MINUTE })

    val error = farAhead.startChat(me, other).exceptionOrNull()
    assertEquals(PERMISSION_DENIED, (error as FirebaseFirestoreException).code)
  }

  @Test
  fun observeOpenChatsOf_leavesOutClosedMalformedAndOthersChats() = withTimeoutBlocking {
    val id = mine.startChat(me, other).getOrThrow()
    val open = Timestamp(Date(System.currentTimeMillis() + 60_000))
    writeBypassingRules("direct_chats/${me}_closed", chat(listOf(me, "closed"), PAST))
    writeBypassingRules("direct_chats/${me}_bad", mapOf("memberUids" to listOf(me, "bad")))
    writeBypassingRules("direct_chats/x_y", chat(listOf("x", "y"), open))
    // Caches every chat of mine, so the first emission already holds them all
    myDb.collection("direct_chats").whereArrayContains("memberUids", me).get(Source.SERVER).await()

    assertEquals(listOf(id), mine.observeOpenChatsOf(me).first().map { it.id })
  }

  private fun close(id: String) = writeBypassingRules("direct_chats/$id", mapOf("closesAt" to PAST))

  private fun chat(members: List<String>, closesAt: Timestamp) =
      mapOf("memberUids" to members, "createdAt" to PAST, "closesAt" to closesAt)

  private fun inMinutes(minutes: Int) =
      Timestamp(Date(System.currentTimeMillis() + minutes * MINUTE))

  private companion object {
    const val MY_APP = "direct-chat-test-me"
    const val OTHER_APP = "direct-chat-test-other"

    /** Short enough for a test that goes offline, long enough for the emulator to answer. */
    const val SHORT_TIMEOUT_MS = 1_000L

    const val MINUTE = 60_000L

    /** Long enough ago that the phone's own clock tells a chat closed then is closed. */
    val PAST = Timestamp(Date(System.currentTimeMillis() - 60 * MINUTE))
  }
}
