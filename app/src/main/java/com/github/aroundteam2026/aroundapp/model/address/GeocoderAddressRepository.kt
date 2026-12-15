// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.address

import android.location.Address
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.common.contains
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Searches addresses with a [Geocoding], listing at most [MAX_SUGGESTIONS]. Around a known view it
 * looks both within [BIAS_RADIUS_METERS] of its centre and anywhere, nearby matches first. Even
 * when matches around the view fill the list, the last place goes to the first match outside that
 * area, if there is one, so another town can still be found. It fails only when every lookup fails.
 */
class GeocoderAddressRepository(private val geocoding: Geocoding) : AddressSearchRepository {

  override suspend fun search(query: String, near: GeoBounds?): AddressSearchResult {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return AddressSearchResult.Found(emptyList())
    if (!geocoding.isAvailable) return AddressSearchResult.Unavailable
    val bias = biasArea(near)
    // Around the view and anywhere at the same time; without a bias area, anywhere alone
    val (nearby, anywhere) =
        coroutineScope {
          val nearby = bias?.let { async { lookUp(trimmed, it) } }
          val anywhere = async { lookUp(trimmed, null) }
          nearby?.await() to anywhere.await()
        }
    if (nearby == null && anywhere == null) return AddressSearchResult.Failed
    return AddressSearchResult.Found(merge(nearby.orEmpty(), anywhere.orEmpty(), bias))
  }

  /**
   * [nearby] first, then [anywhere], each listed once and at most [MAX_SUGGESTIONS] in all. The
   * world lookup can also return matches within [bias], beyond those the nearby lookup had room
   * for, so the last place is kept for the first match outside [bias] when it would be cut off.
   */
  private fun merge(
      nearby: List<AddressSuggestion>,
      anywhere: List<AddressSuggestion>,
      bias: GeoBounds?,
  ): List<AddressSuggestion> {
    val listed = (nearby + anywhere).distinct().take(MAX_SUGGESTIONS)
    val otherTown = anywhere.firstOrNull { bias == null || it.location !in bias } ?: return listed
    return if (otherTown in listed) listed else listed.take(MAX_SUGGESTIONS - 1) + otherTown
  }

  /** The suggestions for [query] within [within], or null when the lookup fails. */
  private suspend fun lookUp(query: String, within: GeoBounds?): List<AddressSuggestion>? =
      try {
        geocoding.fromName(query, MAX_SUGGESTIONS, within).mapNotNull { it.toSuggestion() }
      } catch (_: IOException) {
        null
      }

  companion object {
    /** How many suggestions a search lists at most. */
    const val MAX_SUGGESTIONS = 5

    /** How far around the view's centre the first lookup goes. */
    const val BIAS_RADIUS_METERS = 20_000.0
  }
}

/**
 * The bounds the first lookup searches: [BIAS_RADIUS_METERS] around the centre of [view], or null
 * when there is no view, or when either crosses the antimeridian, which the geocoder can't take.
 */
private fun biasArea(view: GeoBounds?): GeoBounds? {
  if (view == null || view.west > view.east) return null
  val centre = Location((view.south + view.north) / 2, (view.west + view.east) / 2)
  return centre.boundsWithin(GeocoderAddressRepository.BIAS_RADIUS_METERS).takeIf {
    it.west <= it.east
  }
}

/**
 * This address as a suggestion: a named place, such as "EPFL", above its street, postcode and town;
 * a street and number above the postcode and town; or else its full line, split at the first comma.
 * Null when it has no coordinates or nothing to show.
 */
private fun Address.toSuggestion(): AddressSuggestion? {
  if (!hasLatitude() || !hasLongitude()) return null
  val street = listOfNotNull(thoroughfare, subThoroughfare).joinToString(" ").ifBlank { null }
  val town = listOfNotNull(postalCode, locality).joinToString(" ").ifBlank { null }
  val location = Location(latitude, longitude)
  val place = placeName(street)
  if (place != null) {
    return AddressSuggestion(
        place,
        listOfNotNull(street, town).joinToString(", ").ifBlank { null },
        location,
    )
  }
  val title = street ?: featureName?.takeIf { it.isNotBlank() }
  if (title != null) return AddressSuggestion(title, town, location)
  val line = getAddressLine(0)?.takeIf { it.isNotBlank() } ?: return null
  val parts = line.split(",", limit = 2).map { it.trim() }
  return AddressSuggestion(parts[0], parts.getOrNull(1)?.ifBlank { null }, location)
}

/**
 * The name of the place at this address, or null when it has none. Geocoders also put the house
 * number or the street in [Address.getFeatureName]; those are not a place's name.
 */
private fun Address.placeName(street: String?): String? {
  val name = featureName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val notAName =
      listOfNotNull(subThoroughfare, thoroughfare, street).any {
        it.trim().equals(name, ignoreCase = true)
      }
  return if (notAName || street == null) null else name
}
