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

  // #915: a message refused after it waited to send comes back the same way
  @Test
  fun giveBack_onAnEmptyField_putsTheTextBackAndShowsTheError() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)

        draft.giveBack("On our way")

        assertTrue(draft.sendFailed.value)
        assertEquals("On our way", draft.text.value)
      }

  @Test
  fun giveBack_keepsWhatWasTypedMeanwhile() =
      runTest(UnconfinedTestDispatcher()) {
        val draft = ChatDraft(this)
        draft.set("Running late")

        draft.giveBack("On our way")

        assertTrue(draft.sendFailed.value)
        assertEquals("Running late", draft.text.value)
      }
}
