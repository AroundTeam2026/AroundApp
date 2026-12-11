// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.OfflineHint
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.create.walkingMinutes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The sheet that shows [explorer] when their pin or card is picked: their picture, name, walking
 * time, until when they are free, and "Start chat".
 *
 * "Start chat" is off offline, with the hint saying why, and while [starting], so a second tap
 * doesn't open two; a line above it says when [startFailed]. Dragging it down, tapping outside it
 * or its close button calls [onDismiss]. Where it doesn't fit, as in landscape on a phone, it
 * scrolls.
 *
 * @param picture The explorer's picture, or null without one or until loaded.
 * @param offline Whether the device is offline.
 * @param onStartChat Called with the explorer's uid.
 * @param zone The time zone "free until" is shown in.
 * @param starting Whether a chat is being started.
 * @param startFailed Whether the last try to start a chat with this explorer failed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplorerProfileSheet(
    explorer: NearbyExplorer,
    picture: ImageBitmap?,
    offline: Boolean,
    onStartChat: (uid: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    starting: Boolean,
    startFailed: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  ModalBottomSheet(
      onDismissRequest = onDismiss,
      modifier = modifier.testTag(C.Tag.EXPLORER_PROFILE_SHEET),
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      shape = AroundCorners.BottomSheet,
      containerColor = colors.surface,
  ) {
    ExplorerProfileContent(
        explorer,
        picture,
        offline,
        onStartChat,
        onDismiss,
        zone,
        starting,
        startFailed,
    )
  }
}

/** What the sheet holds: the explorer, how to reach them, and "Start chat". */
@Composable
internal fun ExplorerProfileContent(
    explorer: NearbyExplorer,
    picture: ImageBitmap?,
    offline: Boolean,
    onStartChat: (uid: String) -> Unit,
    onDismiss: () -> Unit,
    zone: ZoneId,
    starting: Boolean,
    startFailed: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  Column(
      Modifier.fillMaxWidth()
          // The sheet is never taller than the window, so in landscape it scrolls to "Start chat"
          .verticalScroll(rememberScrollState())
          .padding(horizontal = AroundSpacing.CardPadding)
          .padding(bottom = AroundSpacing.ExtraLarge),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
      RoundButton(
          R.drawable.ic_close,
          R.string.explorer_profile_close,
          CLOSE_SIZE,
          CLOSE_SIZE,
          Modifier.testTag(C.Tag.EXPLORER_PROFILE_CLOSE),
          onClick = onDismiss,
      )
    }
    ProfileAvatar(
        picture,
        null,
        Modifier.size(PICTURE_SIZE).testTag(C.Tag.EXPLORER_PROFILE_PICTURE),
    )
    Text(explorer.name, style = AroundTextStyles.SheetTitle, color = colors.onSurface)
    val freeUntil = freeUntilText(explorer.availableUntil, zone)
    Row(horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap)) {
      explorer.distanceMeters?.let {
        ExplorerTag(
            stringResource(R.string.explorer_profile_walk_time, walkingMinutes(it)),
            C.Tag.EXPLORER_PROFILE_WALK_TIME,
            filled = true,
        )
      }
      ExplorerTag(
          stringResource(R.string.explorer_profile_free_until, freeUntil),
          C.Tag.EXPLORER_PROFILE_FREE_UNTIL,
          filled = false,
      )
    }
    Text(
        stringResource(
            R.string.explorer_profile_invite,
            explorer.name,
            freeUntil,
            CHAT_DURATION.inWholeHours,
        ),
        style = AroundTextStyles.BodyMedium,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    if (offline) OfflineHint()
    if (startFailed) {
      Text(
          stringResource(R.string.explorer_profile_start_chat_failed),
          Modifier.testTag(C.Tag.EXPLORER_PROFILE_START_FAILED).semantics {
            liveRegion = LiveRegionMode.Polite
          },
          style = AroundTextStyles.BodyMedium,
          color = colors.error,
          textAlign = TextAlign.Center,
      )
    }
    Button(
        onClick = { onStartChat(explorer.uid) },
        enabled = !offline && !starting,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = BUTTON_MIN_HEIGHT)
                .testTag(C.Tag.EXPLORER_PROFILE_START_CHAT),
        shape = CircleShape,
    ) {
      Icon(painterResource(R.drawable.ic_chat), null, Modifier.size(ICON_SIZE))
      Text(
          stringResource(R.string.explorer_profile_start_chat),
          Modifier.padding(start = AroundSpacing.Small),
          style = AroundTextStyles.Button,
      )
    }
  }
}

/** One of the chips under the name: filled for the walking time, outlined for "free until". */
@Composable
internal fun ExplorerTag(text: String, tag: String, filled: Boolean) {
  val colors = MaterialTheme.colorScheme
  Surface(
      Modifier.testTag(tag),
      shape = CircleShape,
      color = if (filled) colors.tertiary else colors.surface,
      contentColor = if (filled) colors.onTertiary else colors.onSurface,
      border = if (filled) null else BorderStroke(1.dp, colors.outline),
  ) {
    Text(
        text,
        Modifier.padding(
            horizontal = AroundSpacing.CompactGap,
            vertical = AroundSpacing.ExtraSmall,
        ),
        style = AroundTextStyles.Badge,
    )
  }
}

/** [epochMillis] as a time of day in [zone], 24-hour or 12-hour as the phone is set. */
@Composable
internal fun freeUntilText(epochMillis: Long, zone: ZoneId): String {
  val locale = LocalConfiguration.current.locales[0]
  val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
  val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
  return DateTimeFormatter.ofPattern(pattern, locale)
      .withZone(zone)
      .format(Instant.ofEpochMilli(epochMillis))
}

private val PICTURE_SIZE = 96.dp
private val CLOSE_SIZE = 36.dp
private val ICON_SIZE = 24.dp
private val BUTTON_MIN_HEIGHT = 52.dp
