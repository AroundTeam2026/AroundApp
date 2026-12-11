// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerStyle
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
 * Marks each of [pins] on the map: its area, and a pin for each but the one keyed [selectedPinKey],
 * whose card [QuestCardOverlay] draws over the map. [onMarkerClick] reports the pin the SDK picked,
 * for the screen's hit test.
 *
 * Each pin is an image, redrawn only when its icon changes. Opening a pin removes its marker, and
 * closing it adds a new one.
 */
@Composable
@GoogleMapComposable
fun QuestMarkers(
    pins: List<VenuePin>,
    selectedPinKey: String?,
    style: MarkerStyle,
    onMarkerClick: (VenuePin) -> Unit,
) {
  markersFor(pins, selectedPinKey).forEach { marker ->
    val pin = marker.pin
    key(marker.key) {
      // Real metres on the ground, so the area grows as the explorer zooms in
      val area = pin.area(style)
      Circle(
          center = area.center,
          radius = area.radiusMeters,
          fillColor = area.fill,
          strokeWidth = 0f,
      )
      if (!marker.open) {
        MarkerComposable(
            pin.icon,
            style,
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
          QuestPin(pin.icon, style = style)
        }
      }
    }
  }
}

/**
 * What the map draws for [pin]: its area, and its pin at [zIndex] unless it is [open].
 *
 * The Maps SDK doesn't reliably redraw a marker that is given a new image, so the venue's picture,
 * which arrives after the pin is drawn, changes the pin's [key]: it gets a new marker.
 */
internal data class QuestMarker(val pin: VenuePin, val open: Boolean, val zIndex: Float) {
  /** Identifies the pin's marker on the map, with the venue's picture or not. */
  val key: String
    get() = "${pin.key}${if (pin.icon is VenueAvatar.Picture) PICTURE_KEY_SUFFIX else ""}"
}

/**
 * The marker of each of [pins], [open] for the pin keyed [selectedPinKey], drawn in list order from
 * top to bottom, like the hit test: the last pin is at 0, and each earlier one a step above.
 */
internal fun markersFor(pins: List<VenuePin>, selectedPinKey: String?): List<QuestMarker> =
    pins.mapIndexed { index, pin ->
      QuestMarker(pin, pin.key == selectedPinKey, (pins.lastIndex - index).toFloat())
    }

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
