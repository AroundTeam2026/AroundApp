// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles

/**
 * What the map needs for its Explorers mode; without it, the map has no Quests / Explorers switch.
 *
 * @property viewModel Finds the explorers around the user and loads their pictures.
 * @property onChatStarted Called with the id of the chat once one was started from an explorer's
 *   sheet, to open it.
 */
class MapExplorers(
    val viewModel: NearbyExplorersViewModel,
    val onChatStarted: (chatId: String) -> Unit,
)

/**
 * What the Explorers mode shows over the map: the "Nearby explorers" pill, which opens the nearby
 * sheet with the explorers of [state]; a note over the pill when [state] has none, because nobody
 * is around or passes its filters; and the profile sheet of the explorer picked by [selectedUid],
 * as long as they are still listed. [onDismiss] is called when the profile sheet is closed, and
 * when the picked explorer is no longer in the loaded list, so their sheet doesn't come back on its
 * own once they show up again.
 *
 * @param listOpen Whether the nearby sheet is open; [onListOpenChange] opens and closes it.
 * @param onFiltersChange Called with the filters the user picks in the sheet.
 * @param onPick Called with the explorer whose card is tapped.
 * @param onRetry Called when the user taps the sheet's "Try again", to look for the position or the
 *   explorers again.
 * @param pulledUpTop How far under the top the pulled-up sheet stops.
 * @param short Whether the map is shorter than [SHORT_MAP_HEIGHT], as for [NearbySheet].
 */
@Composable
internal fun ExplorersOverlay(
    state: NearbyExplorersUiState,
    selectedUid: String?,
    onStartChat: (uid: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    listOpen: Boolean = false,
    onListOpenChange: (Boolean) -> Unit = {},
    onFiltersChange: (ExplorerFilters) -> Unit = {},
    onPick: (NearbyExplorer) -> Unit = {},
    onRetry: () -> Unit = {},
    pulledUpTop: Dp = PULLED_UP_TOP,
    short: Boolean = false,
    explorerPictures: Map<String, ImageBitmap> = emptyMap(),
) {
  Box(modifier.fillMaxSize()) {
    if (listOpen) {
      NearbySheet(onClose = { onListOpenChange(false) }, pulledUpTop, short) {
          listExtraHeight,
          headerModifier ->
        ExplorersPager(
            state.status,
            state.explorers,
            state.filters,
            onFiltersChange,
            explorerPictures,
            onOpen = onPick,
            onClose = { onListOpenChange(false) },
            onRetry = onRetry,
            listExtraHeight = listExtraHeight,
            headerModifier = headerModifier,
        )
      }
    } else {
      Column(
          Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(AroundSpacing.Large),
          verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
      ) {
        if (state.status == ExplorersStatus.LOADED && state.explorers.isEmpty()) {
          Surface(
              Modifier.align(Alignment.CenterHorizontally).testTag(C.Tag.EXPLORERS_EMPTY),
              shape = CircleShape,
              color = MaterialTheme.colorScheme.surface,
              contentColor = MaterialTheme.colorScheme.onSurface,
              shadowElevation = NOTE_ELEVATION,
          ) {
            Text(
                stringResource(
                    if (state.filters.isActive) R.string.explorers_none_match
                    else R.string.explorers_none_nearby
                ),
                Modifier.padding(horizontal = AroundSpacing.Large, vertical = AroundSpacing.Medium),
                style = AroundTextStyles.BodyMedium,
            )
          }
        }
        NearbyButton(
            onClick = { onListOpenChange(true) },
            modifier = Modifier.align(Alignment.End),
            text = R.string.explorers_pill,
            tag = C.Tag.EXPLORERS_BUTTON,
        )
      }
    }
    val picked = state.explorers.firstOrNull { it.uid == selectedUid }
    // A reload or a lost position doesn't mean they left, so only a loaded list forgets them
    val pickedLeft = selectedUid != null && picked == null && state.status == ExplorersStatus.LOADED
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(pickedLeft) { if (pickedLeft) currentOnDismiss() }
    picked?.let {
      ExplorerProfileSheet(
          it,
          pictureOf(it, explorerPictures),
          state.offline,
          onStartChat,
          onDismiss,
          starting = state.startingChat,
          startFailed = state.startChatFailedFor == it.uid,
      )
    }
  }
}

private val NOTE_ELEVATION = 6.dp
