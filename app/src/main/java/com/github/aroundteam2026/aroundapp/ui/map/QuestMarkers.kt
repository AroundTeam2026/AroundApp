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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerStyle
import com.github.aroundteam2026.aroundapp.ui.map.marker.QuestGroupPin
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
 * Marks each of [groups] on the map: the area of each of their pins, and a marker for each group
 * but the open pin keyed [selectedPinKey], whose card [QuestCardOverlay] draws over the map. A
 * single pin's marker is its pin, and a group's shows how many pins it holds. [onMarkerClick]
 * reports the marker the SDK picked, for the screen's hit test.
 *
 * Each marker is an image, redrawn only when its icon or count changes. Opening a pin removes its
 * marker, and closing it adds a new one.
 */
@Composable
@GoogleMapComposable
internal fun QuestMarkers(
    groups: List<PinGroup>,
    selectedPinKey: String?,
    style: MarkerStyle,
    onMarkerClick: (PinGroup) -> Unit,
) {
  groups.forEach { group ->
    group.pins.forEach { pin ->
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
    }
  }
  markersFor(groups, selectedPinKey).forEach { marker ->
    if (marker.open) return@forEach
    val group = marker.group
    key(marker.key) {
      MarkerComposable(
          group.pins.size,
          group.pins.first().icon,
          style,
          state = rememberUpdatedMarkerState(group.location.toLatLng()),
          contentDescription = group.description(),
          anchor = QuestMarkerAnchor,
          zIndex = marker.zIndex,
          onClick = {
            onMarkerClick(group)
            // Handled: no info window, and the camera stays put
            true
          },
      ) {
        if (group.isGroup) QuestGroupPin(group.pins.size, style = style)
        else QuestPin(group.pins.single().icon, style = style)
      }
    }
  }
}

/**
 * What the map draws for [group]: its marker at [zIndex], unless it is the [open] pin.
 *
 * The Maps SDK doesn't reliably redraw a marker that is given a new image, so the venue's picture,
 * which arrives after the pin is drawn, changes the pin's [key]: it gets a new marker. So does a
 * group that gains or loses a pin.
 */
internal data class QuestMarker(val group: PinGroup, val open: Boolean, val zIndex: Float) {
  /** Identifies the marker on the map: a pin's, with the venue's picture or not, or a group's. */
  val key: String
    get() =
        if (group.isGroup) group.pins.joinToString(GROUP_KEY_SEPARATOR, GROUP_KEY_PREFIX) { it.key }
        else {
          val pin = group.pins.single()
          "${pin.key}${if (pin.icon is VenueAvatar.Picture) PICTURE_KEY_SUFFIX else ""}"
        }
}

/**
 * The marker of each of [groups], [open] for the pin keyed [selectedPinKey], drawn in list order
 * from top to bottom, like the hit test: the last is at 0, and each earlier one a step above.
 */
internal fun markersFor(groups: List<PinGroup>, selectedPinKey: String?): List<QuestMarker> =
    groups.mapIndexed { index, group ->
      QuestMarker(group, group.isOpen(selectedPinKey), (groups.lastIndex - index).toFloat())
    }

private const val GROUP_KEY_PREFIX = "group:"
private const val GROUP_KEY_SEPARATOR = "+"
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

/** What screen readers say for this marker: its pin's description, or how many pins it groups. */
@Composable
internal fun PinGroup.description(): String =
    if (isGroup) pluralStringResource(R.plurals.map_group_description, pins.size, pins.size)
    else pins.single().description()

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
