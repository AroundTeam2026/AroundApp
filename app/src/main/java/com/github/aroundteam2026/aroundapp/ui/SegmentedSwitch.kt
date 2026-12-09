// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing

/** One segment of a [SegmentedSwitch]: its label, and the tag of its node in tests. */
data class SwitchSegment<T>(val value: T, val label: Int, val tag: String)

/**
 * A row of pill segments with the one of [selected] filled: the map's mode switch and Quest
 * details' Details | Messages. Tapping a segment calls [onSelect] with its value.
 *
 * @param fillWidth Whether the segments share the width of the row, their labels centred, rather
 *   than wrapping their labels.
 */
@Composable
fun <T> SegmentedSwitch(
    segments: List<SwitchSegment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    textStyle: TextStyle,
    verticalPadding: Dp,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  Row(
      modifier.selectableGroup(),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
  ) {
    segments.forEach { segment ->
      val picked = segment.value == selected
      Text(
          stringResource(segment.label),
          Modifier.then(if (fillWidth) Modifier.weight(1f) else Modifier)
              .clip(AroundPillShape)
              .background(if (picked) colors.primary else Color.Transparent)
              .selectable(picked, role = Role.Tab, onClick = { onSelect(segment.value) })
              .testTag(segment.tag)
              .padding(horizontal = horizontalPadding, vertical = verticalPadding),
          color = if (picked) colors.onPrimary else colors.onSurface,
          style = textStyle,
          textAlign = if (fillWidth) TextAlign.Center else null,
      )
    }
  }
}
