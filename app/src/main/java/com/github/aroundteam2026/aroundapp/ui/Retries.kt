// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.withIndex

/**
 * The "Try again" of a list that listens to the backend: [retry] listens again, and [listening] is
 * the flow to put in the screen's state.
 */
internal class Retries {
  /** A tap on "Try again". Not a state: one replayed on coming back would count as a retry. */
  private val taps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  /** Listens again, after listening failed. */
  fun retry() {
    taps.tryEmit(Unit)
  }

  /**
   * What [listen] emits, started again by each [retry]. Only a retry starts with [loading]: the
   * first listening starts from the screen's initial state, and coming back to the screen keeps the
   * last list while it listens again (#581).
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun <T> listening(loading: T, listen: () -> Flow<T>): Flow<T> =
      taps
          .onStart { emit(Unit) }
          // Counted per subscription, so coming back to the screen starts again at 0
          .withIndex()
          .flatMapLatest { (attempt, _) -> listen().onStart { if (attempt > 0) emit(loading) } }
}
