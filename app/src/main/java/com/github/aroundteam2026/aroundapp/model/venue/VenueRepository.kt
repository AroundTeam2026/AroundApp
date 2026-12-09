// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.venue

import com.github.aroundteam2026.aroundapp.model.common.Location
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** Reads, creates and updates [Venue]s. ViewModels depend on this interface only. */
interface VenueRepository {
  /** Emits the current venue and subsequent changes, or null when [venueId] does not exist. */
  fun observeVenue(venueId: String): Flow<Venue?>

  /**
   * Emits the venues among [venueIds] that exist, in unspecified order, and again whenever one
   * changes; an empty list at once for no ids.
   *
   * The default uses one [observeVenue] listener per venue, so test doubles get it for free; a
   * backend should override it with a query.
   */
  fun observeVenues(venueIds: Set<String>): Flow<List<Venue>> =
      if (venueIds.isEmpty()) flowOf(emptyList())
      else combine(venueIds.map(::observeVenue)) { venues -> venues.filterNotNull() }

  /** Returns the venue for [venueId], or null when it does not exist. */
  suspend fun getVenue(venueId: String): Venue?

  /**
   * Creates [venue]. Fails with [IllegalStateException] if a venue with its id already exists,
   * without replacing it.
   */
  suspend fun createVenue(venue: Venue): Result<Unit>

  /**
   * Replaces the [Venue.location], [Venue.radiusMeters] and [Venue.address] of [venueId] together.
   * Fails with [IllegalArgumentException], creating nothing, if the venue doesn't exist. The
   * ViewModel, not this, keeps [radiusMeters] within [VenueLimits].
   *
   * @param venueId Id of the venue to update.
   * @param location The marker the venue placed on the map.
   * @param radiusMeters Distance from [location] within which a visit counts.
   * @param address The street address the venue picked for [location], or null to clear it.
   */
  suspend fun setArea(
      venueId: String,
      location: Location,
      radiusMeters: Int,
      address: String?,
  ): Result<Unit>

  /**
   * Replaces the [Venue.name] of [venueId]. Fails with [IllegalArgumentException], creating
   * nothing, if the venue doesn't exist. The ViewModel, not this, trims [name] and checks it
   * against [VenueLimits].
   *
   * @param venueId Id of the venue to rename.
   * @param name The venue's new name.
   */
  suspend fun setName(venueId: String, name: String): Result<Unit>

  /**
   * Replaces the [Venue.pictureUrl] of [venueId]. Fails with [IllegalArgumentException], creating
   * nothing, if the venue doesn't exist.
   *
   * @param venueId Id of the venue to update.
   * @param pictureUrl Where the venue's picture was uploaded, or null to remove it.
   */
  suspend fun setPicture(venueId: String, pictureUrl: String?): Result<Unit>
}
