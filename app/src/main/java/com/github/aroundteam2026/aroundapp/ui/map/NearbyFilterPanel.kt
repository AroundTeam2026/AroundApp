// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.DISABLED_ALPHA

// The panel's own geometry, from Figma (frame 2016:1872); its gaps come from AroundSpacing
private val LABEL_WIDTH = 58.dp
private val OPTIONS_PADDING = 3.dp
private val OPTION_PADDING = 6.dp

/**
 * The room around each label sized to fit, both sides together: what a 360 dp wide phone leaves.
 */
private val OPTION_ROOM = 10.dp
private val OUTLINE_WIDTH = 1.dp

/**
 * The nearby quests' filters, as in Figma: a row of options for the distance and one for the
 * reward, the chosen one filled in purple. Without [locationOn] there is no distance to filter by,
 * so its options can't be chosen.
 *
 * @param filters The filters chosen now.
 * @param onFiltersChange Called with the filters after the explorer picks an option.
 */
@Composable
fun NearbyFilterPanel(
    filters: NearbyFilters,
    locationOn: Boolean,
    onFiltersChange: (NearbyFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
  FilterPanel(modifier) {
    FilterRow(
        R.string.map_nearby_filter_distance,
        options = DistanceFilter.entries,
        selected = filters.distance,
        label = ::distanceLabel,
        enabled = locationOn,
        onSelect = { onFiltersChange(filters.copy(distance = it)) },
    )
    FilterRow(
        R.string.map_nearby_filter_reward,
        options = RewardFilter.entries,
        selected = filters.reward,
        label = ::rewardLabel,
        enabled = true,
        onSelect = { onFiltersChange(filters.copy(reward = it)) },
        sizeToLabels = true,
    )
  }
}

/** The frame of the quests' and explorers' filters: their [rows], then [onReset]'s button. */
@Composable
internal fun FilterPanel(
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    rows: @Composable ColumnScope.() -> Unit,
) {
  Column(
      modifier
          .testTag(C.Tag.NEARBY_FILTERS)
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium)
          .padding(AroundSpacing.Medium),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
  ) {
    rows()
    onReset?.let {
      TextButton(
          onClick = it,
          modifier = Modifier.align(Alignment.End).testTag(C.Tag.NEARBY_FILTERS_RESET),
      ) {
        Text(stringResource(R.string.map_nearby_filter_reset), style = AroundTextStyles.Badge)
      }
    }
  }
}

/**
 * One filter: its [title], then its [options] side by side, [selected] filled in purple. They are
 * equally wide, or with [sizeToLabels] as wide as their labels need and about the same room around
 * each, so that long and short labels fit on one line together on a narrow phone.
 */
@Composable
internal fun <T> FilterRow(
    title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    sizeToLabels: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  val measurer = if (sizeToLabels) rememberTextMeasurer() else null
  val room = with(LocalDensity.current) { OPTION_ROOM.toPx() }
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        stringResource(title),
        Modifier.width(LABEL_WIDTH),
        color = colors.onSurfaceVariant,
        style = AroundTextStyles.Badge,
    )
    Row(
        Modifier.weight(1f)
            .border(OUTLINE_WIDTH, colors.outline, AroundCorners.InsetField)
            .padding(OPTIONS_PADDING)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
    ) {
      options.forEach { option ->
        val isSelected = option == selected
        val content = if (isSelected) colors.onPrimary else colors.onSurface
        val text = stringResource(label(option))
        val share =
            measurer?.measure(text, AroundTextStyles.Badge)?.size?.width?.let { it + room } ?: 1f
        Surface(
            selected = isSelected,
            onClick = { onSelect(option) },
            modifier = Modifier.weight(share).semantics { role = Role.RadioButton },
            enabled = enabled,
            shape = AroundCorners.SegmentedOption,
            color = if (isSelected) colors.primary else Color.Transparent,
        ) {
          Box(Modifier.padding(vertical = OPTION_PADDING), Alignment.Center) {
            Text(
                text,
                color = if (enabled) content else content.copy(alpha = DISABLED_ALPHA),
                style = AroundTextStyles.Badge,
            )
          }
        }
      }
    }
  }
}

private fun distanceLabel(distance: DistanceFilter) =
    when (distance) {
      DistanceFilter.ANY -> R.string.map_nearby_filter_any
      DistanceFilter.WITHIN_500_M -> R.string.map_nearby_filter_500_m
      DistanceFilter.WITHIN_1_KM -> R.string.map_nearby_filter_1_km
      DistanceFilter.WITHIN_3_KM -> R.string.map_nearby_filter_3_km
    }

private fun rewardLabel(reward: RewardFilter) =
    when (reward) {
      RewardFilter.ANY -> R.string.map_nearby_filter_any
      RewardFilter.DISCOUNT -> R.string.map_nearby_filter_discount
      RewardFilter.FREE_ITEM -> R.string.map_nearby_filter_free_item
      RewardFilter.OTHER -> R.string.map_nearby_filter_other
    }

/**
 * The chosen filters in words, for the pager's counter, e.g. "within 3 km · discounts", or null
 * when none is set.
 */
@Composable
internal fun filterSummary(filters: NearbyFilters): String? {
  val distance =
      when (filters.distance) {
        DistanceFilter.ANY -> null
        DistanceFilter.WITHIN_500_M -> stringResource(R.string.map_nearby_within_500_m)
        DistanceFilter.WITHIN_1_KM -> stringResource(R.string.map_nearby_within_1_km)
        DistanceFilter.WITHIN_3_KM -> stringResource(R.string.map_nearby_within_3_km)
      }
  val reward =
      when (filters.reward) {
        RewardFilter.ANY -> null
        RewardFilter.DISCOUNT -> stringResource(R.string.map_nearby_discounts)
        RewardFilter.FREE_ITEM -> stringResource(R.string.map_nearby_free_items)
        RewardFilter.OTHER -> stringResource(R.string.map_nearby_other_rewards)
      }
  return when {
    distance != null && reward != null -> stringResource(R.string.map_nearby_pair, distance, reward)
    else -> distance ?: reward
  }
}
