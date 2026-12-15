// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What [ChatDraft] does when a send ends after it left the text field. The ViewModels' tests cover
 * sending itself.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ChatDraftTest {
  private val gate = CompletableDeferred<Unit>()

  @Test
  fun aFailedSend_keepsWhatWasTypedMeanwhile() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)
        draft.set("On our way")
        draft.send { gate.await() }
        draft.set("Running late")

        gate.completeExceptionally(IOException("refused"))

        assertTrue(draft.sendFailed.value)
        assertEquals("Running late", draft.text.value)
      }

  @Test
  fun aCancelledSend_isNotShownAsFailed() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)
        draft.set("On our way")
        draft.send { gate.await() }

        gate.cancel()

        assertFalse(draft.sendFailed.value)
        assertEquals("", draft.text.value)
      }

  // #915, #1036: a message refused after it waited to send comes back as a failed send
  @Test
  fun refused_inAnOpenChat_keepsItAsNotSent_andPutsTheTextBackWithTheError() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)

        draft.refused("On our way", SENT_AT, chatOpen = true)

        assertEquals(
            listOf(RefusedMessage("not-sent-0", "On our way", SENT_AT)),
            draft.notSent.value,
        )
        assertTrue(draft.sendFailed.value)
        assertEquals("On our way", draft.text.value)
      }

  @Test
  fun refused_inAnOpenChat_keepsWhatWasTypedMeanwhile() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)
        draft.set("Running late")

        draft.refused("On our way", SENT_AT, chatOpen = true)

        assertTrue(draft.sendFailed.value)
        assertEquals("Running late", draft.text.value)
      }

  // The field is gone once the chat is closed
  @Test
  fun refused_inAClosedChat_keepsItAsNotSent_butGivesNothingBack() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)

        draft.refused("On our way", SENT_AT, chatOpen = false)

        assertEquals(listOf("On our way"), draft.notSent.value.map { it.text })
        assertFalse(draft.sendFailed.value)
        assertEquals("", draft.text.value)
      }

  @Test
  fun refused_twice_keepsBothInOrder_withDistinctIds() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)

        draft.refused("First", SENT_AT, chatOpen = false)
        draft.refused("Second", SENT_AT + 1, chatOpen = false)

        assertEquals(listOf("First", "Second"), draft.notSent.value.map { it.text })
        assertEquals(listOf("not-sent-0", "not-sent-1"), draft.notSent.value.map { it.id })
      }

  private companion object {
    const val SENT_AT = 1_000L
  }
}
