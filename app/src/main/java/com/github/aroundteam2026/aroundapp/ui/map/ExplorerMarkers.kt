// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.graphics.Point
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.PointerShape
import com.github.aroundteam2026.aroundapp.ui.quest.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.quest.initialsOf
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.google.android.gms.maps.Projection
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberUpdatedMarkerState

/**
 * Marks each of [explorers] on the map with a pin showing their picture, or their initials until it
 * arrives or when they have none. The pictures are downloaded from [pictures], each once.
 * [onMarkerClick] is called with the explorer whose pin is tapped.
 *
 * Like [QuestMarkers], each pin is drawn as an image, redrawn only when what it shows changes.
 */
@Composable
@GoogleMapComposable
fun ExplorerMarkers(
    explorers: List<NearbyExplorer>,
    pictures: UserPictureRepository,
    onMarkerClick: (NearbyExplorer) -> Unit,
) {
  val loaded = rememberExplorerPictures(explorers, pictures)
  explorers.forEachIndexed { index, explorer ->
    key(explorer.uid) {
      val picture = pictureOf(explorer, loaded)
      MarkerComposable(
          // What the image shows: the name for the initials, and the picture once it is here
          explorer.name to picture,
          state = rememberUpdatedMarkerState(explorer.location.toLatLng()),
          contentDescription = stringResource(R.string.explorer_pin_description, explorer.name),
          anchor = QuestMarkerAnchor,
          // The nearest explorer draws on top, as [explorerAt] picks it where pins overlap
          zIndex = -index.toFloat(),
          onClick = {
            onMarkerClick(explorer)
            // Handled: no info window, and the camera stays put
            true
          },
      ) {
        ExplorerPin(explorer, picture)
      }
    }
  }
}

/**
 * An explorer's pin: their [picture], or their initials on a colour of their own, in a ring, with a
 * pointer under it whose tip, at the bottom centre, marks where they are.
 */
@Composable
fun ExplorerPin(explorer: NearbyExplorer, picture: ImageBitmap?, modifier: Modifier = Modifier) {
  val ring = MaterialTheme.colorScheme.surface
  Box(modifier.testTag(C.Tag.EXPLORER_PIN).size(PIN_DIAMETER, PIN_HEIGHT)) {
    Box(
        Modifier.offset((PIN_DIAMETER - POINTER_WIDTH) / 2, POINTER_TOP)
            .size(POINTER_WIDTH, POINTER_HEIGHT)
            .background(ring, PointerShape)
    )
    ExplorerAvatar(
        explorer,
        picture,
        AroundTextStyles.Button,
        C.Tag.EXPLORER_PIN_PICTURE,
        Modifier.size(PIN_DIAMETER).shadow(PIN_SHADOW, CircleShape),
    )
    // The ring is drawn over the avatar's edge
    Box(Modifier.size(PIN_DIAMETER).border(RING_WIDTH, ring, CircleShape))
  }
}

/**
 * An explorer's round avatar: their [picture], cropped to fill it, or their initials in
 * [initialsStyle] on the colour of their own ([explorerPinColor]) while it loads or if they have
 * none. The pin on the map and the card in the list both draw it, so they match.
 *
 * @param pictureTag The test tag of the picture, when it is shown.
 * @param modifier Gives the avatar its size, and whatever the pin adds around it.
 */
@Composable
internal fun ExplorerAvatar(
    explorer: NearbyExplorer,
    picture: ImageBitmap?,
    initialsStyle: TextStyle,
    pictureTag: String,
    modifier: Modifier = Modifier,
) {
  Box(
      modifier.clip(CircleShape).background(explorerPinColor(explorer.uid)),
      contentAlignment = Alignment.Center,
  ) {
    if (picture != null) {
      Image(
          picture,
          null,
          Modifier.fillMaxSize().testTag(pictureTag),
          contentScale = ContentScale.Crop,
      )
    } else {
      Text(initialsOf(explorer.name), color = AroundColors.Paper, style = initialsStyle)
    }
  }
}

/** The pictures of [explorers], by url, downloaded through [pictures] as they come into view. */
@Composable
internal fun rememberExplorerPictures(
    explorers: List<NearbyExplorer>,
    pictures: UserPictureRepository,
): Map<String, ImageBitmap> {
  val scope = rememberCoroutineScope()
  val loader = remember(pictures) { ProfilePictures(scope, pictures) }
  LaunchedEffect(explorers) { loader.load(explorers.mapNotNull { it.pictureUrl }) }
  return loader.pictures.collectAsState().value
}

/** The picture of [explorer] among the [loaded] ones, by url: null while it isn't here yet. */
internal fun pictureOf(explorer: NearbyExplorer, loaded: Map<String, ImageBitmap>): ImageBitmap? =
    explorer.pictureUrl?.let { loaded[it] }

/** [explorerAt], with where each explorer stands read from the map's [projection]. */
internal fun explorerAt(
    tap: Offset?,
    explorers: List<NearbyExplorer>,
    density: Density,
    projection: Projection?,
): NearbyExplorer? {
  val project: ((NearbyExplorer) -> Point)? = projection?.let { map ->
    { explorer -> map.toScreenLocation(explorer.location.toLatLng()) }
  }
  return explorerAt(tap, explorers, density, project)
}

/**
 * The explorer whose pin is under [tap], in map pixels, or null for bare map. [project] says where
 * on screen an explorer stands, which is where the tip of their pin is; null while the map can't
 * tell yet. The nearest explorer wins where pins overlap, as [explorers] is nearest first.
 *
 * The Maps SDK doesn't always report which marker a tap picked, so the screen matches the tap
 * itself, as it does for the quests' pins.
 */
internal fun explorerAt(
    tap: Offset?,
    explorers: List<NearbyExplorer>,
    density: Density,
    project: ((NearbyExplorer) -> Point)?,
): NearbyExplorer? {
  if (tap == null || project == null) return null
  val halfWidth = with(density) { PIN_DIAMETER.toPx() } / 2
  val height = with(density) { PIN_HEIGHT.toPx() }
  return explorers.firstOrNull {
    val tip = project(it)
    tap.x in (tip.x - halfWidth)..(tip.x + halfWidth) && tap.y in (tip.y - height)..tip.y.toFloat()
  }
}

/**
 * The colour behind [uid]'s initials: one of the design's, always the same for the same explorer.
 */
internal fun explorerPinColor(uid: String): Color = PIN_COLORS[uid.hashCode().mod(PIN_COLORS.size)]

private val PIN_COLORS =
    listOf(AroundColors.DarkPurple, AroundColors.Tertiary, AroundColors.MapLabel, AroundColors.Sage)

private val PIN_DIAMETER = 52.dp
private val POINTER_WIDTH = 16.dp
private val POINTER_HEIGHT = 12.dp
private val POINTER_TOP = 48.dp
private val PIN_HEIGHT = 62.dp
private val RING_WIDTH = 3.dp
private val PIN_SHADOW = 4.dp
