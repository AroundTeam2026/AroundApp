// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C

/**
 * A round button floating on the map, as the FF.1 frames draw Locate and the chats, showing [icon],
 * which screen readers announce as [label].
 */
@Composable
internal fun MapRoundButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Surface(
      onClick = onClick,
      modifier =
          modifier.size(BUTTON_SIZE).semantics {
            contentDescription = label
            role = Role.Button
          },
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surface,
      contentColor = MaterialTheme.colorScheme.onSurface,
      shadowElevation = BUTTON_ELEVATION,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(painterResource(icon), null, Modifier.size(ICON_SIZE))
    }
  }
}

/** The map's Locate button, in place of Google's square one. */
@Composable
internal fun LocateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  MapRoundButton(
      R.drawable.ic_my_location,
      stringResource(R.string.use_my_location),
      onClick,
      modifier.testTag(C.Tag.MAP_LOCATE_BUTTON),
  )
}

// Sizes from the FF.1 frames
private val BUTTON_SIZE = 48.dp
private val ICON_SIZE = 22.dp
private val BUTTON_ELEVATION = 4.dp
