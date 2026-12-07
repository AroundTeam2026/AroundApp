// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.venue

import com.github.aroundteam2026.aroundapp.model.common.Location

/**
 * A venue's business profile: its name, where it is, and the area in which a visit to it counts.
 * Each account has at most one venue.
 *
 * @property id Id of the venue, equal to its owner's uid.
 * @property name The business name shown to explorers.
 * @property location Where the venue is, or null until the venue confirms its marker on the map.
 * @property radiusMeters Distance from [location] within which a visit counts. The rules keep it
 *   between [VenueLimits.MIN_RADIUS_METERS] and [VenueLimits.MAX_RADIUS_METERS]; the repository
 *   doesn't check. Pass [VenueLimits.DEFAULT_RADIUS_METERS] for a venue without an area yet.
 * @property address Street address, or null for none. The app sets it only through
 *   [VenueRepository.setArea], with [location].
 * @property createdAt Creation time, in epoch milliseconds, set by the caller.
 * @property featuredQuestId Id of the quest the venue wants shown first, or null for none. It isn't
 *   checked, so screens fall back to their own order if it names no valid quest of the venue.
 * @property pictureUrl The Cloud Storage location of the venue's profile picture, or null for none.
 *   The app sets it only through [VenueRepository.setPicture].
 */
data class Venue(
    val id: String,
    val name: String,
    val location: Location?,
    val radiusMeters: Int,
    val address: String?,
    val createdAt: Long,
    val featuredQuestId: String? = null,
    val pictureUrl: String? = null,
)
