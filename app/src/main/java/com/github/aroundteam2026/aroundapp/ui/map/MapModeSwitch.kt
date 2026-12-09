// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.SegmentedSwitch
import com.github.aroundteam2026.aroundapp.ui.SwitchSegment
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
    SegmentedSwitch(
        listOf(
            SwitchSegment(MapMode.QUESTS, R.string.map_mode_quests, C.Tag.MAP_MODE_QUESTS),
            SwitchSegment(MapMode.EXPLORERS, R.string.map_mode_explorers, C.Tag.MAP_MODE_EXPLORERS),
        ),
        mode,
        onModeChange,
        AroundTextStyles.FieldLabel,
        verticalPadding = SEGMENT_PADDING_V,
        horizontalPadding = SEGMENT_PADDING_H,
        modifier = Modifier.padding(AroundSpacing.ExtraSmall),
    )
  }
}

private val SWITCH_ELEVATION = 6.dp
private val SEGMENT_PADDING_H = 18.dp
private val SEGMENT_PADDING_V = 9.dp
