// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.aroundteam2026.aroundapp.R

/** The nearby explorers' filters, in the quests' [FilterPanel], resettable while one is set. */
@Composable
internal fun ExplorerFilterPanel(
    filters: ExplorerFilters,
    onFiltersChange: (ExplorerFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
  FilterPanel(
      modifier,
      onReset = { onFiltersChange(ExplorerFilters()) }.takeIf { filters.isActive },
  ) {
    FilterRow(
        R.string.explorers_filter_walk,
        WalkFilter.entries,
        filters.walk,
        label = {
          when (it) {
            WalkFilter.ANY -> R.string.map_nearby_filter_any
            WalkFilter.WITHIN_5_MIN -> R.string.explorers_filter_5_min
            WalkFilter.WITHIN_10_MIN -> R.string.explorers_filter_10_min
            WalkFilter.WITHIN_20_MIN -> R.string.explorers_filter_20_min
          }
        },
        enabled = true,
        onSelect = { onFiltersChange(filters.copy(walk = it)) },
    )
    FilterRow(
        R.string.explorers_filter_free_for,
        FreeForFilter.entries,
        filters.freeFor,
        label = {
          when (it) {
            FreeForFilter.ANY -> R.string.map_nearby_filter_any
            FreeForFilter.AT_LEAST_30_MIN -> R.string.explorers_filter_30_min
            FreeForFilter.AT_LEAST_1_H -> R.string.explorers_filter_1_h
            FreeForFilter.AT_LEAST_3_H -> R.string.explorers_filter_3_h
          }
        },
        enabled = true,
        onSelect = { onFiltersChange(filters.copy(freeFor = it)) },
    )
  }
}
