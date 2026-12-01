// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.quest.create.walkingMinutes
import com.github.aroundteam2026.aroundapp.ui.quest.initialsOf
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.ZoneId

/**
 * An explorer in the nearby list: their [picture], or their initials on a colour of their own,
 * their name, how long they are away on foot and until when they are free, as in Figma (frame
 * 5623:32408). Tapping it calls [onClick], which opens their profile sheet.
 *
 * @param zone The time zone "free until" is shown in.
 */
@Composable
internal fun ExplorerCard(
    explorer: NearbyExplorer,
    picture: ImageBitmap?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
  val colors = MaterialTheme.colorScheme
  Row(
      modifier
          .testTag(C.Tag.EXPLORER_CARD)
          .fillMaxWidth()
          .clickable(
              onClickLabel = stringResource(R.string.explorers_open_profile),
              role = Role.Button,
              onClick = onClick,
          )
          .padding(vertical = AroundSpacing.Medium),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.InsetPadding),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
        Modifier.size(AVATAR_SIZE).clip(CircleShape).background(explorerPinColor(explorer.uid)),
        contentAlignment = Alignment.Center,
    ) {
      if (picture != null) {
        Image(
            picture,
            null,
            Modifier.fillMaxSize().testTag(C.Tag.EXPLORER_CARD_PICTURE),
            contentScale = ContentScale.Crop,
        )
      } else {
        Text(
            initialsOf(explorer.name),
            color = AroundColors.Paper,
            style = AroundTextStyles.AvatarLarge,
        )
      }
    }
    Column(
        Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
    ) {
      Text(
          explorer.name,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = AroundTextStyles.CardTitle,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap)) {
        explorer.distanceMeters?.let {
          ExplorerTag(
              stringResource(R.string.explorer_profile_walk_time, walkingMinutes(it)),
              C.Tag.EXPLORER_CARD_WALK_TIME,
              filled = true,
          )
        }
        ExplorerTag(
            stringResource(
                R.string.explorer_profile_free_until,
                freeUntilText(explorer.availableUntil, zone),
            ),
            C.Tag.EXPLORER_CARD_FREE_UNTIL,
            filled = false,
        )
      }
    }
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        Modifier.size(CHEVRON_SIZE),
        tint = colors.onSurfaceVariant,
    )
  }
}

private val AVATAR_SIZE = 60.dp
private val CHEVRON_SIZE = 20.dp
