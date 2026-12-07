// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.location

import com.github.aroundteam2026.aroundapp.model.common.Location

/**
 * Gives the device's position. [currentLocation] is approximate and cheap, enough for maps, while
 * [currentPreciseLocation] requests a fresh, fine-permission fix where the explorer's real position
 * matters: checking a venue visit, or showing them to nearby explorers.
 */
interface LocationRepository {
  /**
   * The device's approximate position, or null if the permission is missing or revoked meanwhile,
   * location is off, or location services fail or have no fix.
   */
  suspend fun currentLocation(): Location?

  /**
   * A fresh precise position, or null without fine permission, with location turned off, or when no
   * fix comes within a bounded time, e.g. indoors.
   */
  suspend fun currentPreciseLocation(): Location?
}
