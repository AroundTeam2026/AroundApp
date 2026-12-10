// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val MINUTE_MS = 60_000L

/**
 * The time now, as given by [clock] in epoch milliseconds, then again every minute. The lists that
 * drop what has ended, such as the chats that closed, tick on it.
 */
fun everyMinute(clock: () -> Long = System::currentTimeMillis): Flow<Long> = flow {
  while (true) {
    emit(clock())
    delay(MINUTE_MS)
  }
}
