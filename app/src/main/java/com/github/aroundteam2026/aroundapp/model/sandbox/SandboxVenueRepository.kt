// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import kotlinx.coroutines.flow.Flow

/** [VenueRepository] of a tutorial, on the venues of [world]. */
class SandboxVenueRepository(private val world: SandboxWorld) : VenueRepository {
  override fun observeVenue(venueId: String): Flow<Venue?> = world.observe { it.venue(venueId) }

  override fun observeVenues(venueIds: Set<String>): Flow<List<Venue>> = world.observe {
    it.venues.filter { venue -> venue.id in venueIds }
  }

  override suspend fun getVenue(venueId: String): Venue? = world.state.value.venue(venueId)

  override suspend fun createVenue(venue: Venue): Result<Unit> = world.write {
    check(it.venue(venue.id) == null) { "Venue ${venue.id} already exists" }
    it.copy(venues = it.venues + venue)
  }

  override suspend fun setArea(
      venueId: String,
      location: Location,
      radiusMeters: Int,
      address: String?,
  ): Result<Unit> =
      updateExisting(venueId) {
        it.copy(location = location, radiusMeters = radiusMeters, address = address)
      }

  override suspend fun setName(venueId: String, name: String): Result<Unit> =
      updateExisting(venueId) { it.copy(name = name) }

  override suspend fun setPicture(venueId: String, pictureUrl: String?): Result<Unit> =
      updateExisting(venueId) { it.copy(pictureUrl = pictureUrl) }

  /** Applies [change] to the venue [venueId], or refuses the write if there is none. */
  private fun updateExisting(venueId: String, change: (Venue) -> Venue): Result<Unit> =
      world.write {
        requireNotNull(it.venue(venueId)) { "No venue with id $venueId" }
        it.copy(venues = it.venues.replace({ venue -> venue.id == venueId }, change))
      }

  private fun SandboxSnapshot.venue(id: String) = venues.find { it.id == id }
}
