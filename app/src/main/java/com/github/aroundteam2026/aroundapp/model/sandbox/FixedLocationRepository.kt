// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository

/** A phone that stays at [position], whatever the real one says. */
class FixedLocationRepository(private val position: Location) : LocationRepository {
  override suspend fun currentLocation(): Location = position

  override suspend fun currentPreciseLocation(): Location = position
}
