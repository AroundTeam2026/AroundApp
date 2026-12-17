// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.contains
import com.github.aroundteam2026.aroundapp.model.presence.ExplorerPresence
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.roundedForPresence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * [PresenceRepository] of a tutorial: being visible there shows the user to no real explorer. Times
 * come from the clock of [world].
 */
class SandboxPresenceRepository(private val world: SandboxWorld) : PresenceRepository {
  private val presences = MutableStateFlow<Map<String, ExplorerPresence>>(emptyMap())

  override suspend fun show(uid: String, location: Location, availableUntil: Long): Result<Unit> {
    val shown = ExplorerPresence(uid, location.roundedForPresence(), availableUntil, world.now())
    presences.update { it + (uid to shown) }
    return Result.success(Unit)
  }

  override suspend fun hide(uid: String): Result<Unit> {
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
