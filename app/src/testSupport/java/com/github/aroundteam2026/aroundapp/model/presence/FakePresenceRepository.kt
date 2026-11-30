// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.contains
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [PresenceRepository] for tests.
 *
 * Like the real one, [show] replaces the explorer's presence and rounds its location, [hide]
 * deletes it, and [observeOwn] keeps emitting a presence past its `availableUntil` until it is
 * hidden. It doesn't check roles. Not thread-safe; use one instance per test.
 *
 * @param now Clock for [ExplorerPresence.updatedAt], in epoch milliseconds.
 */
class FakePresenceRepository(private val now: () -> Long = System::currentTimeMillis) :
    PresenceRepository {
  /** While non-null, [show] and [hide] fail with it and change nothing. */
  var forcedFailure: Throwable? = null

  private val presences = MutableStateFlow<Map<String, ExplorerPresence>>(emptyMap())

  override suspend fun show(uid: String, location: Location, availableUntil: Long): Result<Unit> {
    forcedFailure?.let {
      return Result.failure(it)
    }
    val presence = ExplorerPresence(uid, location.roundedForPresence(), availableUntil, now())
    presences.update { it + (uid to presence) }
    return Result.success(Unit)
  }

  override suspend fun hide(uid: String): Result<Unit> {
    forcedFailure?.let {
      return Result.failure(it)
    }
    presences.update { it - uid }
    return Result.success(Unit)
  }

  override fun observeOwn(uid: String): Flow<ExplorerPresence?> =
      presences.map { it[uid] }.distinctUntilChanged()

  override fun observeNearby(bounds: GeoBounds, now: Long): Flow<List<ExplorerPresence>> =
      presences
          .map { all -> all.values.filter { it.location in bounds && it.availableUntil > now } }
          .distinctUntilChanged()
}
