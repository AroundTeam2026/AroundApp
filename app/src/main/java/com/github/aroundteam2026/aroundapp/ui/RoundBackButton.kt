// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape

/**
 * The round back button of the venue page, the direct chat and the chat lists' headers
 * (`ChatListHeader`): a chevron in an outlined circle, read out as "Back". Tapping it calls
 * [onBack].
 */
@Composable
internal fun RoundBackButton(onBack: () -> Unit, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Surface(
      onClick = onBack,
      shape = AroundPillShape,
      color = colors.surface,
      border = BorderStroke(BORDER_WIDTH, colors.outline),
      modifier = modifier.size(ROUND_BACK_BUTTON_SIZE),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
          painterResource(R.drawable.ic_chevron_left),
          stringResource(R.string.back),
          tint = colors.onSurface,
      )
    }
  }
}

/** The side of the round back button, which a header's spacer matches to centre its title. */
internal val ROUND_BACK_BUTTON_SIZE = 44.dp
private val BORDER_WIDTH = 1.dp
