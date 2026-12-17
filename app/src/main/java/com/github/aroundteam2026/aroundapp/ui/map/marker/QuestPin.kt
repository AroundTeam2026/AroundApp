// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map.marker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.QuestMarkerHitTest
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar

/**
 * A venue's closed marker: [icon] on a light circle in a ring, whose pointer's tip, at the bottom
 * centre, marks the venue; a picture fills the circle inside the ring. [QuestMarkerHitTest] mirrors
 * its size and outline, so keep the two in sync.
 */
@Composable
fun QuestPin(
    icon: VenueAvatar,
    modifier: Modifier = Modifier,
    style: MarkerStyle = MarkerDefaults.style(),
) {
  PinFrame(modifier.testTag(C.Tag.QUEST_PIN), style) {
    val dimensions = style.dimensions
    val padding = if (icon.fillsCircle) dimensions.pinRingWidth else dimensions.pinIconPadding
    icon.Content(
        tint = style.colors.accent,
        modifier = Modifier.size(dimensions.pinDiameter).padding(padding),
    )
  }
}

/**
 * The marker of [count] venues whose pins overlap on the map: their count on a pin like
 * [QuestPin]'s, of the same size and outline, so [QuestMarkerHitTest] matches it the same way.
 */
@Composable
fun QuestGroupPin(
    count: Int,
    modifier: Modifier = Modifier,
    style: MarkerStyle = MarkerDefaults.style(),
) {
  PinFrame(modifier.testTag(C.Tag.QUEST_GROUP_PIN), style) {
    Text(
        count.toString(),
        Modifier.size(style.dimensions.pinDiameter).wrapContentSize(),
        color = style.colors.accent,
        style = style.typography.groupCount,
    )
  }
}

/** The pin's ring and pointer, with its light circle, under [content], centred on the circle. */
@Composable
private fun PinFrame(modifier: Modifier, style: MarkerStyle, content: @Composable () -> Unit) {
  val dimensions = style.dimensions
  val colors = style.colors
  Box(
      modifier
          .size(
              width = dimensions.pinDiameter,
              height = dimensions.pinDiameter + dimensions.pointerHeight,
          )
          // The ring's colour fills the whole pin, pointer included; the circle covers its middle
          .background(colors.pinRing, style.pinShape),
      contentAlignment = Alignment.TopCenter,
  ) {
    Box(
        Modifier.size(dimensions.pinDiameter)
            .padding(dimensions.pinRingWidth)
            .background(colors.pinSurface, CircleShape)
    )
    content()
  }
}
