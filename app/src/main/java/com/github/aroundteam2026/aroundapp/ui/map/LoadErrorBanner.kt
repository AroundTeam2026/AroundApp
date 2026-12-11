// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.github.aroundteam2026.aroundapp.R

/**
 * Says what the map failed to load, so it shows no pins although there may be some around, with a
 * "Try again" button, as in Figma (frame 4484:9165): the quests or their venues, or the explorers
 * in Explorers mode.
 *
 * @param title What failed to load, such as "Couldn't load quests".
 * @param onTryAgain Called when the explorer taps "Try again", tagged [tryAgainTag].
 * @param tag The banner's test tag.
 * @param tryAgainTag The "Try again" button's test tag.
 * @param modifier Places the banner; the map stacks it with its other banners at the top.
 * @param retrying Whether a retry waits for its answer, so "Try again" can't be tapped yet.
 */
@Composable
fun LoadErrorBanner(
    title: String,
    onTryAgain: () -> Unit,
    tag: String,
    tryAgainTag: String,
    modifier: Modifier = Modifier,
    retrying: Boolean = false,
) {
  MapBanner(
      icon = R.drawable.ic_cloud_off,
      title = title,
      caption = stringResource(R.string.map_load_failed_detail),
      action = stringResource(R.string.try_again),
      onAction = onTryAgain,
      actionTag = tryAgainTag,
      modifier = modifier.testTag(tag),
      actionEnabled = !retrying,
      isError = true,
  )
}
