// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerStyle
import com.github.aroundteam2026.aroundapp.ui.map.marker.QuestCard
import com.github.aroundteam2026.aroundapp.ui.map.marker.QuestPin
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapNotNull

/**
 * Marks each of [pins] on the map: a pin, or the card of the pin keyed [selectedPinKey], over its
 * area. [onMarkerClick] reports the marker the SDK picked, and [onCardSize] the open card's size,
 * for the screen's hit test.
 *
 * Each marker is an image, redrawn only when what it shows changes; opening or closing a pin
 * replaces its marker (see [QuestMarker]).
 */
@Composable
@GoogleMapComposable
fun QuestMarkers(
    pins: List<VenuePin>,
    selectedPinKey: String?,
    style: MarkerStyle,
    onMarkerClick: (VenuePin) -> Unit,
    onCardSize: (key: String, IntSize) -> Unit,
) {
  markersFor(pins, selectedPinKey).forEach { marker ->
    val pin = marker.pin
    key(pin.key) {
      // Real metres on the ground, so the area grows as the explorer zooms in
      val area = pin.area(style)
      Circle(
          center = area.center,
          radius = area.radiusMeters,
          fillColor = area.fill,
          strokeWidth = 0f,
      )
    }
    // A new marker each time the pin opens or closes, rather than the same one changed
    key(marker.key) {
      // Keyed on what the image shows: a pin's icon, or the whole pin for its card
      val keys: Array<Any> = if (marker.open) arrayOf(pin, style) else arrayOf(pin.icon, style)
      MarkerComposable(
          *keys,
          state = rememberUpdatedMarkerState(pin.location.toLatLng()),
          contentDescription = pin.description(),
          anchor = QuestMarkerAnchor,
          zIndex = marker.zIndex,
          onClick = {
            onMarkerClick(pin)
            // Handled: no info window, and the camera stays put
            true
          },
      ) {
        if (marker.open) {
          QuestCard(pin, Modifier.onSizeChanged { onCardSize(pin.key, it) }, style)
        } else {
          QuestPin(pin.icon, style = style)
        }
      }
    }
  }
}

/**
 * What the map draws for [pin]: its pin, or its card while it is [open], at [zIndex].
 *
 * A pin and its card have different [key]s, so opening or closing a pin replaces its marker with a
 * new one, created with its image and [zIndex]. The Maps SDK doesn't reliably redraw a marker that
 * is given a new image: the card could stay blank. The venue's picture, which arrives after the
 * marker is drawn, changes the key too, so it also gets a new marker.
 */
internal data class QuestMarker(val pin: VenuePin, val open: Boolean, val zIndex: Float) {
  /** Identifies the marker on the map: the pin's or its card's, with the venue's picture or not. */
  val key: String
    get() {
      val prefix = if (open) CARD_KEY_PREFIX else PIN_KEY_PREFIX
      val shown = if (open) pin.avatar else pin.icon
      return "$prefix${pin.key}${if (shown is VenueAvatar.Picture) PICTURE_KEY_SUFFIX else ""}"
    }
}

/**
 * The marker of each of [pins]: the card of the pin keyed [selectedPinKey], above every pin, and a
 * pin for the others, drawn in list order from top to bottom, like the hit test.
 *
 * No z-index is negative: the Maps renderer drew a card under pins with negative z-indexes,
 * whatever the card's own. So the last pin is at 0, each earlier one a step above, and the card
 * above them all.
 */
internal fun markersFor(pins: List<VenuePin>, selectedPinKey: String?): List<QuestMarker> =
    pins.mapIndexed { index, pin ->
      val open = pin.key == selectedPinKey
      QuestMarker(pin, open, if (open) pins.size.toFloat() else (pins.lastIndex - index).toFloat())
    }

private const val PIN_KEY_PREFIX = "pin:"
private const val CARD_KEY_PREFIX = "card:"
private const val PICTURE_KEY_SUFFIX = ":picture"

/**
 * A pin's area on the map: a circle of [radiusMeters] on the ground around [center], filled with
 * [fill].
 */
internal data class PinArea(val center: LatLng, val radiusMeters: Double, val fill: Color)

/** The area the map draws around this pin, at the venue's real radius. */
internal fun VenuePin.area(style: MarkerStyle): PinArea =
    PinArea(location.toLatLng(), areaRadiusMeters.toDouble(), style.colors.area)

/** What screen readers say for this pin: its venue and featured quest. */
@Composable
internal fun VenuePin.description(): String =
    stringResource(R.string.map_pin_description, venueName, featuredQuest.title)

/**
 * Reports the part of the world on screen to [onVisibleAreaChanged] each time the camera stops
 * moving, and each time the map changes size, as in split-screen, which shows more or less of the
 * world without moving the camera. Call it from a map's content, which only runs once the map
 * exists.
 *
 * @param mapSize The map's size in pixels.
 */
@Composable
fun ReportVisibleArea(
    cameraPositionState: CameraPositionState,
    mapSize: IntSize,
    onVisibleAreaChanged: (GeoBounds) -> Unit,
) {
  val currentOnVisibleAreaChanged by rememberUpdatedState(onVisibleAreaChanged)
  val currentMapSize by rememberUpdatedState(mapSize)
  LaunchedEffect(cameraPositionState) {
    snapshotFlow {
      Triple(cameraPositionState.isMoving, cameraPositionState.position, currentMapSize)
    }
        .filter { (moving, _, _) -> !moving }
        .mapNotNull { cameraPositionState.projection?.visibleRegion?.latLngBounds?.toGeoBounds() }
        .distinctUntilChanged()
        .collect { currentOnVisibleAreaChanged(it) }
  }
}
