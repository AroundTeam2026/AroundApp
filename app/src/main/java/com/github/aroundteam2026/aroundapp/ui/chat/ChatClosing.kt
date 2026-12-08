// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest

/** How often the time left is refreshed while a chat is open. */
private val TICK_MS = 1.minutes.inWholeMilliseconds

/**
 * Each value with the time by [clock], in epoch milliseconds: at once, then every minute until the
 * time [closesAt] gives, and exactly then, so a chat closes without its screen reopening. Only once
 * if [closesAt] gives null or a time that has passed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.untilClosed(
    clock: () -> Long,
    closesAt: (T) -> Long?,
): Flow<Pair<T, Long>> = transformLatest { value ->
  while (true) {
    val now = clock()
    emit(value to now)
    val end = closesAt(value) ?: break
    if (now >= end) break
    delay(minOf(end - now, TICK_MS))
  }
}
