// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** When [untilClosed] emits, by a clock that starts at 0. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatClosingTest {
  private val minute = 1.minutes.inWholeMilliseconds

  /** The times at which a chat closing at [closesAt] is emitted. */
  private fun assertEmittedAt(closesAt: Long?, vararg times: Long) = runTest {
    val emitted = flowOf("chat").untilClosed({ currentTime }) { closesAt }.toList()

    assertEquals(times.map { "chat" to it }, emitted)
  }

  @Test
  fun anOpenChat_isEmittedEachMinuteAndExactlyWhenItCloses() {
    val closesAt = (2.minutes + 30.seconds).inWholeMilliseconds
    assertEmittedAt(closesAt, 0, minute, 2 * minute, closesAt)
  }

  @Test fun aChatThatHasClosed_isEmittedOnce() = assertEmittedAt(closesAt = 0, 0)

  @Test fun aChatWithoutAClosingTime_isEmittedOnce() = assertEmittedAt(closesAt = null, 0)
}
