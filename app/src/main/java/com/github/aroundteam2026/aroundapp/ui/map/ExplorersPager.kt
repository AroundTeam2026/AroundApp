// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/**
 * The explorers near the user, one [ExplorerCard] under the other in the order of [explorers],
 * nearest first, under a header that counts them. It is what the nearby sheet holds in the map's
 * Explorers mode, as [NearbyQuestPager] is in Quests mode. Past [LIST_MAX_HEIGHT], the list
 * scrolls.
 *
 * Before the explorers are [ExplorersStatus.LOADED], a line says where the search stands instead of
 * the list. With none to list, an empty state replaces it. The filter button opens the distance
 * filter: there is no reward to filter explorers by.
 *
 * @param status Where the search for explorers stands.
 * @param explorers The explorers to list, already ordered and within [filters]'s distance.
 * @param filters The filters [explorers] already passed.
 * @param onFiltersChange Called with the filters the user picks.
 * @param pictures Where the explorers' pictures are downloaded from.
 * @param onOpen Called with a card's explorer when the user taps the card.
 * @param onClose Called when the user taps the close button.
 * @param listExtraHeight How much taller than [LIST_MAX_HEIGHT] the list may grow, e.g. while the
 *   sheet is pulled up.
 */
@Composable
internal fun ExplorersPager(
    status: ExplorersStatus,
    explorers: List<NearbyExplorer>,
    filters: NearbyFilters,
    onFiltersChange: (NearbyFilters) -> Unit,
    pictures: UserPictureRepository,
    onOpen: (NearbyExplorer) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    listExtraHeight: Dp = 0.dp,
) {
  // Saved, so the filters stay open over rotation; they close with the pager
  var filtersOpen by rememberSaveable { mutableStateOf(false) }
  val loaded = rememberExplorerPictures(explorers, pictures)
  val listed = status == ExplorersStatus.LOADED && explorers.isNotEmpty()
  val counter =
      when {
        listed ->
            stringResource(
                R.string.map_nearby_pair,
                pluralStringResource(R.plurals.explorers_count, explorers.size, explorers.size),
                filterSummary(filters) ?: stringResource(R.string.explorers_nearest_first),
            )
        status == ExplorersStatus.LOADED && !filters.isActive ->
            stringResource(R.string.explorers_nobody_visible)
        else -> null
      }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(AroundSpacing.SectionGap)) {
    NearbyHeader(
        stringResource(R.string.explorers_nearby_title),
        counter,
        onClose,
        filtersOpen,
        onToggleFilters = { filtersOpen = !filtersOpen },
        closeLabel = R.string.explorers_close,
        filtersLabel = R.string.explorers_filters,
    )
    if (filtersOpen) {
      NearbyFilterPanel(filters, locationOn = true, onFiltersChange, showReward = false)
    }
    when {
      listed ->
          LazyColumn(
              Modifier.testTag(C.Tag.EXPLORERS_LIST)
                  .fillMaxWidth()
                  .heightIn(max = LIST_MAX_HEIGHT + listExtraHeight)
          ) {
            // Keyed by explorer, so the cards in view keep their place when others come and go
            items(explorers, key = { it.uid }) { explorer ->
              ExplorerCard(explorer, pictureOf(explorer, loaded), onClick = { onOpen(explorer) })
            }
          }
      status == ExplorersStatus.LOADED -> EmptyState(filters.isActive)
      else ->
          Text(
              stringResource(statusText(status)),
              Modifier.testTag(C.Tag.EXPLORERS_STATUS),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = AroundTextStyles.BodyMedium,
          )
    }
  }
}

/** What there is to say while the explorers aren't [ExplorersStatus.LOADED]. */
private fun statusText(status: ExplorersStatus) =
    when (status) {
      ExplorersStatus.NO_LOCATION -> R.string.explorers_no_location
      ExplorersStatus.FAILED -> R.string.explorers_failed
      else -> R.string.explorers_loading
    }

/** No explorer to list: none is visible, or none is within the [filtered] distance. */
@Composable
private fun EmptyState(filtered: Boolean) {
  val colors = MaterialTheme.colorScheme
  Column(
      Modifier.testTag(C.Tag.EXPLORERS_SHEET_EMPTY).fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
  ) {
    Text(
        stringResource(
            if (filtered) R.string.explorers_no_match else R.string.explorers_empty_title
        ),
        color = colors.onSurface,
        textAlign = TextAlign.Center,
        style = AroundTextStyles.Subtitle,
    )
    if (!filtered) {
      Text(
          stringResource(R.string.explorers_empty_body),
          color = colors.onSurfaceVariant,
          textAlign = TextAlign.Center,
          style = AroundTextStyles.BodyMedium,
      )
    }
  }
}
