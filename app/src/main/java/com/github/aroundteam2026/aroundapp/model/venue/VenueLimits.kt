// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex
package com.github.aroundteam2026.aroundapp.model.venue

/**
 * Limits for a venue's name and [Venue.radiusMeters], and the radius a new venue starts with. The
 * repository doesn't check them:
 * [com.github.aroundteam2026.aroundapp.ui.venue.VenueInitializationViewModel] checks the name and
 * [com.github.aroundteam2026.aroundapp.ui.venue.VenueAreaViewModel] keeps the radius in range.
 *
 * The Firestore rules refuse a venue outside these limits too, so changing one means changing
 * `firestore.rules` as well.
 */
object VenueLimits {
  /** Maximum length of a venue's trimmed name, when it is set up or renamed. */
  const val MAX_NAME_LENGTH = 100

  /** Smallest allowed [Venue.radiusMeters]. */
  const val MIN_RADIUS_METERS = 20

  /** Largest allowed [Venue.radiusMeters]. */
  const val MAX_RADIUS_METERS = 200

  /**
   * [Venue.radiusMeters] for the caller to pass when creating a venue that has not defined its own
   * area yet. The repository does not apply it.
   */
  const val DEFAULT_RADIUS_METERS = 50
}
