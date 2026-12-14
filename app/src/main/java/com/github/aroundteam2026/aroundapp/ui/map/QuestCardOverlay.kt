// Portions of this code were generated with the help of Claude
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.graphics.Point
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerStyle
import com.github.aroundteam2026.aroundapp.ui.map.marker.QuestCard

/**
 * The open [pin]'s card, drawn over the map rather than as one of its markers, so no pin is ever
 * drawn over it: the Maps renderer doesn't keep its markers in z-index order while the camera moves
 * or when it draws them all again (#971). Lay it out over the whole map: its pointer stands on
 * [anchor], where the venue is on the map in pixels, as a marker's would. Until the map can tell,
 * [anchor] is null and the card isn't shown.
 *
 * The card takes no touch: a tap on it reaches the map underneath, whose hit test
 * ([QuestMarkerHitTest], told the card's size by [onCardSize]) matches it against the card's shape
 * before the pins. Screen readers open the card with [onOpen].
 *
 * @param anchor Read while placing the card, so the card moves whenever a state it reads changes.
 */
@Composable
fun QuestCardOverlay(
    pin: VenuePin,
    anchor: () -> Point?,
    style: MarkerStyle,
    onCardSize: (key: String, IntSize) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
  QuestCard(pin, modifier.overTheMap(anchor, pin.key, onCardSize, onOpen), style)
}

/**
 * Lays the card keyed [key] out over the whole map, standing on [anchor], reports its size to
 * [onCardSize], and lets screen readers open it with [onOpen]. A plain function rather than
 * composable code, so its lambdas aren't remembered: the card is only composed again when its pin
 * or style changes.
 */
private fun Modifier.overTheMap(
    anchor: () -> Point?,
    key: String,
    onCardSize: (key: String, IntSize) -> Unit,
    onOpen: () -> Unit,
): Modifier =
    // The map shows no marker outside itself either
    clipToBounds()
        .layout { measurable, constraints ->
          val card = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
          // As large as the map, so the card is placed in the map's own pixels
          layout(constraints.maxWidth, constraints.maxHeight) {
            anchor()?.let { card.place(markerTopLeft(it, IntSize(card.width, card.height))) }
          }
        }
        .onSizeChanged { onCardSize(key, it) }
        .semantics(mergeDescendants = true) {
          role = Role.Button
          onClick {
            onOpen()
            true
          }
        }
