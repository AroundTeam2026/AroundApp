// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.venue

import com.github.aroundteam2026.aroundapp.model.common.Location

/**
 * A venue's business profile: its name, where it is, and the area in which a visit to it counts.
 *
 * Each account has at most one venue, so the venue's [id] is its owner's uid.
 *
 * @property id Id of the venue, equal to its owner's uid.
 * @property name The business name shown to explorers.
 * @property location Where the venue is, or null until the venue confirms its marker on the map.
 * @property radiusMeters Distance from [location] within which a visit counts. Checking a visit
 *   against it is not done here. It must be between [VenueLimits.MIN_RADIUS_METERS] and
 *   [VenueLimits.MAX_RADIUS_METERS]: the repository doesn't check it, but the ViewModel that edits
 *   it keeps it in range and the security rules refuse any other. A caller creating a venue that
 *   has not defined its area yet should pass [VenueLimits.DEFAULT_RADIUS_METERS].
 * @property address Street address, or null if the venue did not give one. The app sets it only
 *   through [VenueRepository.setArea], together with [location], and creates venues without one.
 * @property createdAt Creation time, in epoch milliseconds, set by the caller.
 * @property featuredQuestId Id of the quest the venue wants shown first, or null for no preference.
 *   Nothing checks that it names one of the venue's quests, or one that is still valid, so the
 *   screens that show it first fall back to their own order when it doesn't.
 * @property pictureUrl The Cloud Storage location of the venue's profile picture, or null for none.
 *   The app changes it only through [VenueRepository.setPicture].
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
