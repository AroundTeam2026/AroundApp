// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C

/**
 * Says the explorers around failed to load, so Explorers mode shows no pin although there may be
 * explorers around, with a "Try again" button, as [VenuesErrorBanner] does for the quests.
 *
 * @param onTryAgain Called when the explorer taps "Try again"; see
 *   [NearbyExplorersViewModel.onRetry].
 */
@Composable
fun ExplorersErrorBanner(onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
  MapBanner(
      icon = R.drawable.ic_cloud_off,
      title = stringResource(R.string.map_explorers_failed),
      caption = stringResource(R.string.map_explorers_failed_detail),
      action = stringResource(R.string.try_again),
      onAction = onTryAgain,
      actionTag = C.Tag.EXPLORERS_TRY_AGAIN,
      modifier = modifier.testTag(C.Tag.EXPLORERS_ERROR_BANNER),
      isError = true,
  )
}
