// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.google.maps.android.compose.CameraPositionState
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlinx.coroutines.flow.filter

/**
 * What the map draws for some of its pins: one marker, which is the pin's own when [pins] holds
 * one, else a group's showing how many pins it hides, as they overlap at the map's zoom.
 *
 * @property pins The pins under the marker, in key order; never empty.
 * @property zoomToSeparate A little past the zoom at which none of [pins] overlaps another any
 *   more: where a tap on the group zooms, unless it would push some pins off the map (see
 *   [cameraTarget]). A single pin's is never used.
 */
internal data class PinGroup(val pins: List<VenuePin>, val zoomToSeparate: Float = 0f) {
  init {
    require(pins.isNotEmpty()) { "A pin group holds at least one pin" }
  }

  /** Whether the marker stands for several pins, rather than a single pin. */
  val isGroup: Boolean
    get() = pins.size > 1

  /** Where the marker stands: the pin's location, or the middle of the group's pins. */
  val location: Location
    get() =
        if (isGroup)
            Location(pins.map { it.location.lat }.average(), pins.map { it.location.lng }.average())
        else pins.single().location

  /** Whether this is the single pin keyed [selectedPinKey], whose card is open. */
  fun isOpen(selectedPinKey: String?): Boolean = !isGroup && pins.single().key == selectedPinKey
}

/**
 * The markers the map draws for [pins] at [zoom]: a pin that would overlap others, its pin less
 * than [overlapDp] from theirs, joins them in a group, which a tap zooms into.
 *
 * Pins are taken in list order: each pin not yet grouped starts a group, and each later pin closer
 * to it than [overlapDp] joins it. The pin keyed [selectedPinKey] is never grouped, so its open
 * card stays where it is. Nor are pins so close that they would still overlap at
 * [MAX_SEPARATION_ZOOM], as the camera may not zoom in that far: they stand on each other, as
 * without grouping.
 *
 * @param zoom The camera's zoom, as the Maps SDK counts it.
 * @param overlapDp How far apart, in dp on screen, two pins must stand not to overlap: their width.
 */
internal fun groupPins(
    pins: List<VenuePin>,
    zoom: Float,
    selectedPinKey: String?,
    overlapDp: Float,
): List<PinGroup> {
  val points = pins.map { worldPoint(it.location) }
  val scale = 2.0.pow(zoom.toDouble())
  // Below this distance at zoom 0, two pins would still overlap at the deepest zoom
  val inseparable = overlapDp / 2.0.pow(MAX_SEPARATION_ZOOM.toDouble())
  val grouped = BooleanArray(pins.size)
  val groups = mutableListOf<PinGroup>()
  pins.indices.forEach { first ->
    if (grouped[first]) return@forEach
    grouped[first] = true
    val members = mutableListOf(first)
    if (pins[first].key != selectedPinKey) {
      (first + 1 until pins.size)
          .filter { !grouped[it] && pins[it].key != selectedPinKey }
          .forEach { other ->
            val overlaps = points[first].distanceTo(points[other]) * scale < overlapDp
            val separable = members.all { points[it].distanceTo(points[other]) >= inseparable }
            if (overlaps && separable) {
              members += other
              grouped[other] = true
            }
          }
    }
    groups += PinGroup(members.map(pins::get), zoomToSeparate(members.map(points::get), overlapDp))
  }
  return groups
}

/**
 * The zoom at which none of [points] stands less than [overlapDp] from another, plus
 * [ZOOM_PAST_SEPARATION] so they are clearly apart; 0 for a single point.
 */
private fun zoomToSeparate(points: List<WorldPoint>, overlapDp: Float): Float {
  val closest =
      points.withIndex().minOfOrNull { (index, point) ->
        points.drop(index + 1).minOfOrNull(point::distanceTo) ?: Double.MAX_VALUE
      } ?: Double.MAX_VALUE
  if (closest == Double.MAX_VALUE) return 0f
  return log2(overlapDp / closest).toFloat() + ZOOM_PAST_SEPARATION
}

/**
 * Where a tap takes the camera.
 *
 * @property center Where the camera centres.
 * @property zoom The camera's zoom, as the Maps SDK counts it.
 */
internal data class CameraTarget(val center: Location, val zoom: Float)

/**
 * Where a tap on this group takes the camera: the middle of its pins, at [PinGroup.zoomToSeparate],
 * unless some of them would then leave the map. It then stops at the zoom at which they all still
 * fit, [marginDp] inside its edges: the pins that still overlap there stay grouped, for another tap
 * to separate. A map too small to hold them any closer than at [currentZoom], as a short one in
 * split screen, still goes to [PinGroup.zoomToSeparate], as zooming out would undo the tap.
 *
 * @param mapWidthDp The map's width, in dp.
 * @param mapHeightDp The map's height, in dp.
 * @param marginDp How far inside the map's edges the pins stand: room for a marker around them.
 */
internal fun PinGroup.cameraTarget(
    currentZoom: Float,
    mapWidthDp: Float,
    mapHeightDp: Float,
    marginDp: Float,
): CameraTarget {
  val points = pins.map { worldPoint(it.location) }
  val west = points.minOf { it.x }
  val east = points.maxOf { it.x }
  val north = points.minOf { it.y }
  val south = points.maxOf { it.y }
  val center = location(WorldPoint((west + east) / 2, (north + south) / 2))
  val fits =
      listOfNotNull(
              zoomToFit(east - west, mapWidthDp - 2 * marginDp),
              zoomToFit(south - north, mapHeightDp - 2 * marginDp),
          )
          .minOrNull()
  val zoom = if (fits != null && fits > currentZoom) minOf(zoomToSeparate, fits) else zoomToSeparate
  return CameraTarget(center, zoom)
}

/**
 * The zoom at which [span], at zoom 0, takes up [roomDp] on screen; null for no span, which fits at
 * any zoom, and minus infinity for no room, which fits at none.
 */
private fun zoomToFit(span: Double, roomDp: Float): Float? =
    when {
      span <= 0.0 -> null
      roomDp <= 0f -> Float.NEGATIVE_INFINITY
      else -> log2(roomDp / span).toFloat()
    }

/** A point of the world map at zoom 0, in dp: the Maps SDK's Web Mercator, [WORLD_SIZE_DP] wide. */
private data class WorldPoint(val x: Double, val y: Double) {
  fun distanceTo(other: WorldPoint): Double = hypot(x - other.x, y - other.y)
}

/** Where [location] is on the world map at zoom 0, as the Maps SDK projects it. */
private fun worldPoint(location: Location): WorldPoint {
  val sinLat = sin(Math.toRadians(location.lat)).coerceIn(-MAX_SIN_LATITUDE, MAX_SIN_LATITUDE)
  return WorldPoint(
      x = (location.lng + HALF_TURN_DEGREES) / FULL_TURN_DEGREES * WORLD_SIZE_DP,
      y = (HALF - ln((1 + sinLat) / (1 - sinLat)) / (4 * PI)) * WORLD_SIZE_DP,
  )
}

/** The location at [point] of the world map at zoom 0, the reverse of [worldPoint]. */
private fun location(point: WorldPoint): Location =
    Location(
        lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * point.y / WORLD_SIZE_DP)))),
        lng = point.x / WORLD_SIZE_DP * FULL_TURN_DEGREES - HALF_TURN_DEGREES,
    )

/**
 * The camera's zoom, updated each time the camera stops moving, so pins don't regroup at each step
 * of a pinch.
 */
@Composable
internal fun rememberSettledZoom(cameraPositionState: CameraPositionState): State<Float> =
    produceState(cameraPositionState.position.zoom, cameraPositionState) {
      snapshotFlow { cameraPositionState.isMoving to cameraPositionState.position.zoom }
          .filter { (moving, _) -> !moving }
          .collect { (_, zoom) -> value = zoom }
    }

/**
 * The deepest zoom a group asks the camera for. The Maps SDK's normal map reaches 21 almost
 * everywhere; one step less keeps a group from asking for a zoom the camera can't reach.
 */
internal const val MAX_SEPARATION_ZOOM = 20f

/** How far past the zoom at which a group's pins separate a tap on it zooms, so they clearly do. */
internal const val ZOOM_PAST_SEPARATION = 0.25f

/** The width of the whole world at zoom 0, in dp, as the Maps SDK draws it. */
private const val WORLD_SIZE_DP = 256.0

private const val HALF_TURN_DEGREES = 180.0
private const val FULL_TURN_DEGREES = 360.0
private const val HALF = 0.5

/** Keeps the projection of a pole finite: the Maps SDK's map stops well before it anyway. */
private const val MAX_SIN_LATITUDE = 0.9999
