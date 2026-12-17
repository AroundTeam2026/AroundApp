// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The phone's real position if the app may read it, otherwise [default]. Whichever it is first, it
 * stays for the whole tutorial: the practice venue is placed next to it, so a position that changed
 * later, e.g. once the permission is granted, would put the user too far away to send a proof.
 *
 * @param real Reads the phone's position.
 * @param default Where the user is when [real] can't tell: the map's default.
 */
class SandboxLocationRepository(
    private val real: LocationRepository,
    private val default: Location,
) : LocationRepository {
  private val lock = Mutex()
  private var position: Location? = null

  override suspend fun currentLocation(): Location = lock.withLock {
    position ?: (real.currentLocation() ?: default).also { position = it }
  }

  /** The same position as [currentLocation], so an approximate permission is enough. */
  override suspend fun currentPreciseLocation(): Location = currentLocation()
}
