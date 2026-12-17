// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerStyle
import com.github.aroundteam2026.aroundapp.ui.quest.QuestAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.QuestChips
import com.github.aroundteam2026.aroundapp.ui.quest.QuestLine
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.tutorial.testTagAndTarget
import com.github.aroundteam2026.aroundapp.ui.venuepage.AcceptQuestButton
import com.github.aroundteam2026.aroundapp.ui.venuepage.AcceptStatus

// The pager's own geometry, from Figma (frames 2006:688, 5234:29428 and 5488:31322); its gaps
// come from AroundSpacing
/** The avatar's size on a card in the nearby sheet, the quests' and the explorers' alike. */
internal val NEARBY_AVATAR_SIZE = 60.dp
private val LINE_SPACING = 3.dp
private val TITLE_SPACING = 2.dp
private val PIN_SIZE = 52.dp
private val ICON_SIZE = 20.dp
private val SMALL_BUTTON_SIZE = 36.dp

/**
 * The tallest the list grows before it scrolls: as in Figma, the second card shows only in part, so
 * the list reads as scrollable, and the sheet leaves most of the map in view.
 */
internal val LIST_MAX_HEIGHT = 302.dp

/**
 * The quests near the explorer, one card under the other in the order of [quests], under a header
 * that counts them. Past [LIST_MAX_HEIGHT], the list scrolls.
 *
 * A card opens its quest's details, its pin shows the quest on the map, and with [acceptState] its
 * "Accept quest" accepts it as a venue page's bar does. Cards in view stay in view when [quests]
 * change. Without [locationOn], a hint asks for the location; without quests, an empty state shows.
 *
 * @param quests The quests to list, already ordered.
 * @param locationOn Whether the location is on, so [quests] are closest first rather than by venue
 *   name.
 * @param onOpenQuest Called with a card's quest when the card is tapped.
 * @param onShowOnMap Called with a card's quest when its pin is tapped.
 * @param style How the cards look; by default, as in Figma, in the theme's colours.
 * @param onClose Called by the close button, which shows only when given.
 * @param filters The filters [quests] already passed; while one is set, the header names them in
 *   place of the order.
 * @param onFiltersChange Called with the filters the explorer picks. The filter button shows only
 *   when given.
 * @param acceptState Where accepting each quest stands. "Accept quest" shows only when given.
 * @param onAccept Called with a card's quest when its "Accept quest" is tapped.
 * @param listExtraHeight How much taller than [LIST_MAX_HEIGHT] the list may grow, e.g. while the
 *   overlay is pulled up.
 * @param headerScrolls Whether the header scrolls away with the cards, to leave them its room in a
 *   short area.
 * @param headerModifier Applied to the header's title row, as for [NearbyHeader].
 */
@Composable
fun NearbyQuestPager(
    quests: List<NearbyQuest>,
    locationOn: Boolean,
    onOpenQuest: (NearbyQuest) -> Unit,
    onShowOnMap: (NearbyQuest) -> Unit,
    modifier: Modifier = Modifier,
    style: MarkerStyle = NearbyQuestPagerDefaults.style(),
    onClose: (() -> Unit)? = null,
    filters: NearbyFilters = NearbyFilters(),
    onFiltersChange: ((NearbyFilters) -> Unit)? = null,
    acceptState: NearbyAcceptUiState? = null,
    onAccept: (NearbyQuest) -> Unit = {},
    listExtraHeight: Dp = 0.dp,
    headerScrolls: Boolean = false,
    headerModifier: Modifier = Modifier,
) {
  // Saved, so the filters stay open over rotation; they close with the pager
  var filtersOpen by rememberSaveable { mutableStateOf(false) }
  val summary = filterSummary(filters)
  val header: @Composable (counter: String?) -> Unit = { counter ->
    NearbyHeader(
        stringResource(R.string.map_nearby_title),
        counter,
        onClose,
        filtersOpen.takeIf { onFiltersChange != null },
        onToggleFilters = { filtersOpen = !filtersOpen },
        filtersOn = filters.isActive,
        modifier = headerModifier,
    )
    if (filtersOpen && onFiltersChange != null) {
      NearbyFilterPanel(filters, locationOn, onFiltersChange)
    }
  }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(AroundSpacing.SectionGap)) {
    if (quests.isEmpty()) {
      header(summary)
      LocationHint(locationOn)
      Text(
          stringResource(
              if (filters.isActive) R.string.map_nearby_no_match else R.string.map_nearby_empty
          ),
          Modifier.testTag(C.Tag.NEARBY_EMPTY),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = AroundTextStyles.BodyMedium,
      )
    } else {
      QuestList(quests, locationOn, summary, listExtraHeight, headerScrolls, header) { quest ->
        QuestCard(
            quest,
            style,
            onOpen = { onOpenQuest(quest) },
            onShowOnMap = { onShowOnMap(quest) },
            accept =
                acceptState?.let { state ->
                  Accept(state.statusOf(quest.questId), state.canAccept) { onAccept(quest) }
                },
        )
      }
    }
  }
}

/** How the pager looks by default. */
object NearbyQuestPagerDefaults {
  /**
   * The quest card's chips and avatar, sized and set as in Figma, in the theme's colours, light or
   * dark.
   */
  @Composable
  fun style(): MarkerStyle {
    return MarkerDefaults.style(
        typography =
            MarkerDefaults.typography()
                .copy(
                    questTitle = AroundTextStyles.CardTitle,
                    venueName = AroundTextStyles.InlineBody,
                    chip = AroundTextStyles.Badge,
                    initials = AroundTextStyles.AvatarLarge,
                ),
        dimensions =
            MarkerDefaults.dimensions.copy(
                cardAvatarSize = NEARBY_AVATAR_SIZE,
                cardGap = AroundSpacing.InsetPadding,
                cardLineSpacing = LINE_SPACING,
                chipVerticalPadding = AroundSpacing.ExtraSmall,
            ),
    )
  }
}

/**
 * The [title] over [counter] when there is one, the filter button unless [filtersOpen] is null,
 * filled while they are open and marked with a dot while [filtersOn], and the close button when
 * [onClose] is given. [closeLabel] and [filtersLabel] name the buttons for screen readers.
 * [modifier] applies to the row, e.g. for the nearby sheet to measure it.
 */
@Composable
internal fun NearbyHeader(
    title: String,
    counter: String?,
    onClose: (() -> Unit)?,
    filtersOpen: Boolean?,
    onToggleFilters: () -> Unit,
    modifier: Modifier = Modifier,
    @StringRes closeLabel: Int = R.string.map_nearby_close,
    @StringRes filtersLabel: Int = R.string.map_nearby_filters,
    filtersOn: Boolean = false,
) {
  Row(
      modifier,
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TITLE_SPACING)) {
      Text(
          title,
          color = MaterialTheme.colorScheme.onSurface,
          style = AroundTextStyles.OverlayTitle,
      )
      counter?.let {
        Text(
            it,
            Modifier.testTag(C.Tag.NEARBY_COUNTER),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = AroundTextStyles.Caption,
        )
      }
    }
    filtersOpen?.let { open ->
      BadgedBox(badge = { if (filtersOn) Badge(Modifier.testTag(C.Tag.NEARBY_FILTERS_ON)) }) {
        RoundButton(
            R.drawable.ic_sliders,
            filtersLabel,
            SMALL_BUTTON_SIZE,
            SMALL_BUTTON_SIZE,
            selected = open,
            onClick = onToggleFilters,
        )
      }
    }
    onClose?.let {
      RoundButton(
          R.drawable.ic_close,
          closeLabel,
          SMALL_BUTTON_SIZE,
          SMALL_BUTTON_SIZE,
          onClick = it,
      )
    }
  }
}

/**
 * The [header] with how many [quests] there are, then their cards, each drawn by [card], in a list
 * that scrolls past [LIST_MAX_HEIGHT]. Composed only while there are quests, so quests arriving
 * after an empty list start again from the top.
 *
 * @param summary The filters in words, which the header names in place of the order, or null.
 * @param extraHeight How much taller than [LIST_MAX_HEIGHT] the list may grow.
 * @param headerScrolls Whether the header is the list's first item, scrolling away with the cards.
 */
@Composable
private fun QuestList(
    quests: List<NearbyQuest>,
    locationOn: Boolean,
    summary: String?,
    extraHeight: Dp,
    headerScrolls: Boolean,
    header: @Composable (counter: String) -> Unit,
    card: @Composable (NearbyQuest) -> Unit,
) {
  val count = pluralStringResource(R.plurals.map_nearby_count, quests.size, quests.size)
  val order = if (locationOn) R.string.map_nearby_closest_first else R.string.map_nearby_by_name
  val top: @Composable () -> Unit = {
    header(stringResource(R.string.map_nearby_pair, count, summary ?: stringResource(order)))
    LocationHint(locationOn)
  }
  if (!headerScrolls) top()
  LazyColumn(
      Modifier.testTag(C.Tag.NEARBY_LIST)
          .fillMaxWidth()
          .heightIn(max = LIST_MAX_HEIGHT + extraHeight),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraLarge),
  ) {
    if (headerScrolls) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(AroundSpacing.SectionGap)) { top() }
      }
    }
    // Keyed by quest, so the cards in view keep their place when others come and go
    items(quests, key = { it.questId }) { card(it) }
  }
}

/** Without [locationOn], a hint that the location orders the quests closest first. */
@Composable
private fun LocationHint(locationOn: Boolean) {
  if (locationOn) return
  Text(
      stringResource(R.string.map_nearby_location_off),
      Modifier.testTag(C.Tag.NEARBY_LOCATION_HINT),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = AroundTextStyles.BodyMedium,
  )
}

/**
 * A quest's "Accept quest": where accepting it [status] stands, whether it [enabled], and what a
 * tap does.
 */
private class Accept(val status: AcceptStatus, val enabled: Boolean, val onAccept: () -> Unit)

/**
 * One quest's card, tagged with its quest's id after [C.Tag.NEARBY_QUEST]: its venue's avatar, then
 * its title, its venue's name and its chips, which open the quest's details when tapped, as the
 * chevron at the end says. Under them, its pin shows the quest on the map, beside "Accept quest"
 * when [accept] is given.
 */
@Composable
private fun QuestCard(
    quest: NearbyQuest,
    style: MarkerStyle,
    onOpen: () -> Unit,
    onShowOnMap: () -> Unit,
    accept: Accept?,
) {
  val colors = style.colors
  Column(
      Modifier.testTag("${C.Tag.NEARBY_QUEST}_${quest.questId}"),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.SectionGap),
  ) {
    Row(
        Modifier.testTagAndTarget(C.Tag.NEARBY_CARD)
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(R.string.map_nearby_open_details),
                role = Role.Button,
                onClick = onOpen,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      QuestAvatar(quest.avatar, style.avatarStyle, Modifier.testTag(C.Tag.NEARBY_AVATAR))
      Column(
          Modifier.padding(horizontal = style.dimensions.cardGap).weight(1f),
          verticalArrangement = Arrangement.spacedBy(style.dimensions.cardLineSpacing),
      ) {
        QuestLine(
            quest.title,
            C.Tag.NEARBY_QUEST_TITLE,
            style.typography.questTitle,
            colors.onSurface,
            maxLines = 2,
        )
        QuestLine(
            quest.venueName,
            C.Tag.NEARBY_VENUE,
            style.typography.venueName,
            colors.onSurfaceVariant,
        )
        QuestChips(
            quest.reward,
            quest.minPartySize,
            quest.distanceMeters,
            style.chipStyle,
            quest.exactPartySize,
            // Figma sets the chips a little further below the venue's name than the lines' gap
            Modifier.padding(top = AroundSpacing.ExtraSmall),
        )
      }
      Icon(
          painterResource(R.drawable.ic_chevron_right),
          contentDescription = null,
          Modifier.size(ICON_SIZE),
          tint = colors.onSurfaceVariant,
      )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      RoundButton(
          R.drawable.ic_address_pin,
          R.string.map_nearby_show_on_map,
          PIN_SIZE,
          ICON_SIZE,
          Modifier.testTag(C.Tag.NEARBY_SHOW_ON_MAP),
          onClick = onShowOnMap,
      )
      accept?.let {
        AcceptQuestButton(
            it.status,
            it.enabled,
            it.onAccept,
            Modifier.weight(1f),
            tag = C.Tag.NEARBY_ACCEPT,
            acceptedLabel = R.string.accept_quest_accepted_short,
        )
      }
    }
  }
}

/**
 * A round, outlined [size] button showing [icon] at [iconSize], which screen readers announce as
 * [label]: the pin, the close button and the filter button. A toggle passes [selected], which fills
 * it in purple while on; the others leave it null.
 */
@Composable
internal fun RoundButton(
    icon: Int,
    label: Int,
    size: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val filled = selected == true
  OutlinedIconButton(
      onClick,
      modifier.size(size).semantics { selected?.let { this.selected = it } },
      shape = CircleShape,
      colors =
          IconButtonDefaults.outlinedIconButtonColors(
              containerColor = if (filled) colors.primary else colors.background,
              contentColor = if (filled) colors.onPrimary else colors.onSurface,
          ),
      border = if (filled) null else BorderStroke(1.dp, colors.outline),
  ) {
    Icon(painterResource(icon), stringResource(label), Modifier.size(iconSize))
  }
}
