// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/** What the map shows: the venues' quests, or the explorers around the user. */
enum class MapMode {
  QUESTS,
  EXPLORERS,
}

/**
 * The switch at the top of the map: [mode] is the one lit, and tapping a segment calls
 * [onModeChange] with its mode.
 */
@Composable
fun MapModeSwitch(
    mode: MapMode,
    onModeChange: (MapMode) -> Unit,
    modifier: Modifier = Modifier,
) {
  Surface(
      modifier.testTag(C.Tag.MAP_MODE_SWITCH),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surface,
      shadowElevation = SWITCH_ELEVATION,
  ) {
    Row(
        Modifier.padding(AroundSpacing.ExtraSmall).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
    ) {
      Segment(MapMode.QUESTS, R.string.map_mode_quests, C.Tag.MAP_MODE_QUESTS, mode, onModeChange)
      Segment(
          MapMode.EXPLORERS,
          R.string.map_mode_explorers,
          C.Tag.MAP_MODE_EXPLORERS,
          mode,
          onModeChange,
      )
    }
  }
}

@Composable
private fun Segment(
    segment: MapMode,
    label: Int,
    tag: String,
    mode: MapMode,
    onModeChange: (MapMode) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val selected = segment == mode
  Text(
      stringResource(label),
      Modifier.clip(CircleShape)
          .background(if (selected) colors.primary else Color.Transparent)
          .selectable(selected = selected, role = Role.Tab, onClick = { onModeChange(segment) })
          .testTag(tag)
          .padding(horizontal = SEGMENT_PADDING_H, vertical = SEGMENT_PADDING_V),
      color = if (selected) colors.onPrimary else colors.onSurface,
      style = AroundTextStyles.Button.copy(fontSize = SEGMENT_TEXT),
  )
}

private val SWITCH_ELEVATION = 6.dp
private val SEGMENT_PADDING_H = 18.dp
private val SEGMENT_PADDING_V = 9.dp
private val SEGMENT_TEXT = 14.sp
