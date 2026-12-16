// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.os.Looper
import com.google.android.gms.tasks.TaskCompletionSource
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Tests [confirmWithin]: what a write's caller is told, now and if the server answers late. */
@RunWith(RobolectricTestRunner::class)
class ConfirmWithinTest {
  private val write = TaskCompletionSource<Void?>()
  private val lateRefusals = mutableListOf<Exception>()

  private suspend fun confirm(): WriteConfirmation =
      write.task.confirmWithin(TIMEOUT_MS, "ConfirmWithinTest", "a write") { lateRefusals += it }

  /** Runs the Task's listeners, which it posts to the main thread. */
  private fun runListeners() = shadowOf(Looper.getMainLooper()).idle()

  @Test
  fun aWriteAcceptedInTime_isConfirmed() = runTest {
    write.setResult(null)

    assertEquals(WriteConfirmation.CONFIRMED, confirm())
  }

  @Test
  fun aWriteRefusedInTime_throwsAndIsNotReportedAgain() = runTest {
    val refusal = IOException("refused")
    write.setException(refusal)

    val thrown = runCatching { confirm() }.exceptionOrNull()
    // Coroutines may rethrow a copy, with the caller's stack, so the type and message are compared
    assertEquals(IOException::class, thrown?.let { it::class })
    assertEquals(refusal.message, thrown?.message)
    runListeners()
    assertEquals(emptyList<Exception>(), lateRefusals)
  }

  // The timeout fires first, then the refusal lands before confirmWithin resumes: still in time
  @Test
  fun aWriteRefusedJustAfterTheTimeout_throwsAndIsNotReportedAgain() = runTest {
    // Started undispatched, so its timeout is scheduled before the refusal below
    val result = async(start = CoroutineStart.UNDISPATCHED) { runCatching { confirm() } }
    launch {
      delay(TIMEOUT_MS)
      write.setException(IOException("refused"))
      runListeners()
    }

    assertEquals(IOException::class, result.await().exceptionOrNull()?.let { it::class })
    assertEquals(emptyList<Exception>(), lateRefusals)
  }

  @Test
  fun aWriteWithoutAnAnswerInTime_isQueued() = runTest {
    assertEquals(WriteConfirmation.QUEUED, confirm())
  }

  // #915: the caller was told the write would be sent, so a later refusal must reach it
  @Test
  fun aQueuedWriteRefusedLater_reportsTheRefusal() = runTest {
    confirm()
    val refusal = IOException("refused")

    write.setException(refusal)
    runListeners()

    assertEquals(listOf<Exception>(refusal), lateRefusals)
  }

  @Test
  fun aQueuedWriteAcceptedLater_reportsNothing() = runTest {
    confirm()

    write.setResult(null)
    runListeners()

    assertEquals(emptyList<Exception>(), lateRefusals)
  }

  private companion object {
    const val TIMEOUT_MS = 5_000L
  }
}
