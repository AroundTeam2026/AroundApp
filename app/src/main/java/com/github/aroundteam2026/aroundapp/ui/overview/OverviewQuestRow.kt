// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.content.res.Configuration
import android.icu.text.DateFormat as IcuDateFormat
import android.icu.util.TimeZone as IcuTimeZone
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.CancelReservationAction
import com.github.aroundteam2026.aroundapp.ui.quest.CancelStatus
import com.github.aroundteam2026.aroundapp.ui.quest.QuestAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.QuestChips
import com.github.aroundteam2026.aroundapp.ui.quest.QuestLine
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.currentLocale
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.venuepage.venueAvatarStyle
import com.github.aroundteam2026.aroundapp.ui.venuepage.venueQuestChipStyle
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * One accepted quest in the overview, as the Figma card `Overview/Quest card` (after the active
 * quest card of F3): where the reservation stands and its slot, or on a completed card the day it
 * was completed in place of the slot, then the venue's avatar, the quest's title, the venue's name
 * and address, the party size and the reward chip. Tapping it opens the venue's page. With
 * [onCancel], it ends with a button to cancel the reservation, or to leave the party on an
 * [OverviewRow.leave] row, and with [onSendNewProof], with one to send a new proof.
 *
 * @param row The accepted quest to draw.
 * @param onClick Opens the venue's page, or null for a card that can't be tapped.
 * @param clock Tells which day is today, and the time zone the slot is written in.
 * @param cancelStatus How cancelling this reservation stands, which the cancel button shows.
 * @param onCancel Cancels the reservation, or null to draw no cancel button.
 * @param offline Whether the device is offline: the cancel button is then disabled, under a hint
 *   that cancelling needs a connection.
 * @param onSendNewProof Opens the proof form to replace the party's proof, or null to draw no
 *   button.
 * @param proofRetry How trying this card's unsent proof again stands, which its "Try again" shows.
 * @param onRetryProof Tries the unsent proof again, or null to draw no "Try again".
 */
@Composable
fun OverviewQuestRow(
    row: OverviewRow,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
    cancelStatus: CancelStatus = CancelStatus.NONE,
    onCancel: (() -> Unit)? = null,
    offline: Boolean = false,
    onSendNewProof: (() -> Unit)? = null,
    proofRetry: ProofRetryStatus = ProofRetryStatus.NONE,
    onRetryProof: (() -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  Column(
      modifier
          .fillMaxWidth()
          .shadow(
              CARD_ELEVATION,
              AroundShapes.extraLarge,
              ambientColor = AroundColors.CardShadow,
              spotColor = AroundColors.CardShadow,
          )
          .clip(AroundShapes.extraLarge)
          .background(colors.surface)
          .then(
              if (onClick == null) Modifier
              else
                  Modifier.clickable(
                      onClickLabel = stringResource(R.string.overview_open_venue, row.venueName),
                      role = Role.Button,
                      onClick = onClick,
                  )
          )
          .padding(AroundSpacing.Large)
          .testTag("${C.Tag.OVERVIEW_ROW}_${row.reservationId}"),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      val completedOn = completedOn(row, clock)
      Status(row.status, row.proofSender, Modifier.weight(1f), completedOn)
      // Once done, the day it was completed matters more than the slot, and next to the slot it
      // was cut off on a narrow phone (#852)
      if (completedOn == null) Slot(row.slotStart, clock)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      QuestAvatar(row.avatar, venueAvatarStyle().copy(size = AVATAR_SIZE))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(INFO_SPACING)) {
        QuestLine(
            row.questTitle,
            C.Tag.OVERVIEW_ROW_TITLE,
            AroundTextStyles.CardHeading,
            colors.onSurface,
            maxLines = TITLE_MAX_LINES,
        )
        Detail(
            R.drawable.ic_address_pin,
            row.address?.let { stringResource(R.string.overview_venue_address, row.venueName, it) }
                ?: row.venueName,
            C.Tag.OVERVIEW_ROW_VENUE,
        )
        Detail(
            R.drawable.ic_user,
            pluralStringResource(R.plurals.overview_party_size, row.partySize, row.partySize),
            C.Tag.OVERVIEW_ROW_PARTY,
        )
        QuestChips(
            row.reward,
            // The party size has its own line, so the chips leave it out
            minPartySize = QuestLimits.MIN_PARTY_SIZE,
            distanceMeters = null,
            venueQuestChipStyle(),
            exactPartySize = false,
            Modifier.padding(top = REWARD_TOP),
        )
      }
      Icon(
          painterResource(R.drawable.ic_chevron_right),
          // The card's click label already says where it goes
          contentDescription = null,
          tint = colors.onSurfaceVariant,
      )
    }
    if (onRetryProof != null) RetryProofButton(proofRetry, onRetryProof)
    if (proofRetry == ProofRetryStatus.FAILED) RetryProofFailed()
    if (onSendNewProof != null) NewProofButton(onSendNewProof)
    if (onCancel != null) {
      CancelReservationAction(
          cancelStatus,
          row.venueName,
          onCancel,
          offline,
          leave = row.leave == true,
      )
    }
  }
}

/**
 * The filled "Try again" pill of a card whose proof wasn't sent; it reads "Trying again…" and is
 * disabled while the retry starts.
 */
@Composable
private fun RetryProofButton(status: ProofRetryStatus, onClick: () -> Unit) {
  val retrying = status == ProofRetryStatus.RETRYING
  ProofPill(
      stringResource(if (retrying) R.string.overview_retrying_proof else R.string.try_again),
      C.Tag.OVERVIEW_RETRY_PROOF,
      onClick,
      // A double tap tries once; the ViewModel ignores it too
      enabled = !retrying,
  )
}

/** Says the proof couldn't be tried again, e.g. as its photo is gone, so a new one is needed. */
@Composable
private fun RetryProofFailed() {
  Text(
      stringResource(R.string.overview_retry_proof_failed),
      Modifier.testTag(C.Tag.OVERVIEW_RETRY_PROOF_FAILED),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.error,
  )
}

/** The outlined pill at the foot of a card whose proof the party can still replace. */
@Composable
private fun NewProofButton(onClick: () -> Unit) {
  ProofPill(
      stringResource(R.string.send_new_proof),
      C.Tag.OVERVIEW_SEND_NEW_PROOF,
      onClick,
      outlined = true,
  )
}

/**
 * A full-width pill at the foot of a card, for its proof: filled, or [outlined] in the
 * on-primary-container colour. The card's proof buttons all go through it, so they keep one size
 * and shape.
 */
@Composable
private fun ProofPill(
    text: String,
    tag: String,
    onClick: () -> Unit,
    outlined: Boolean = false,
    enabled: Boolean = true,
) {
  val modifier = Modifier.fillMaxWidth().heightIn(min = PROOF_BUTTON_MIN_HEIGHT).testTag(tag)
  if (outlined) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    OutlinedButton(
        onClick,
        modifier,
        enabled = enabled,
        shape = AroundPillShape,
        border = BorderStroke(PROOF_BUTTON_BORDER, color),
    ) {
      Text(text, style = AroundTextStyles.Button, color = color)
    }
  } else {
    Button(onClick, modifier, enabled = enabled, shape = AroundPillShape) {
      Text(text, style = AroundTextStyles.Button)
    }
  }
}

/**
 * Where the reservation stands, in small capitals with its dot, check or cloud, as in the Quests
 * tab's frames: "Waiting to send", "Waiting for the venue" or "Approved"; then, for the proof,
 * "Waiting to upload", "Proof sent" or "Proof sent by Lea" when [sender] Lea sent it, "Completed"
 * with the day [completedOn] if known, "Proof rejected" or "Proof not sent".
 */
@Composable
private fun Status(
    status: OverviewRowStatus,
    sender: ProofSender?,
    modifier: Modifier,
    completedOn: String?,
) {
  val colors = MaterialTheme.colorScheme
  Row(
      modifier.testTag(C.Tag.OVERVIEW_ROW_STATUS),
      horizontalArrangement = Arrangement.spacedBy(STATUS_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val (text, color) =
        when (status) {
          OverviewRowStatus.SENDING -> {
            CloudUpload()
            stringResource(R.string.waiting_to_send) to AroundTheme.colors.accentText
          }
          OverviewRowStatus.WAITING -> {
            Dot(colors.onSurfaceVariant)
            stringResource(R.string.overview_status_waiting) to colors.onSurfaceVariant
          }
          OverviewRowStatus.APPROVED -> {
            Check()
            stringResource(R.string.overview_status_approved) to colors.onSurface
          }
          OverviewRowStatus.UPLOAD_WAITING -> {
            Dot(AroundTheme.colors.accentText)
            stringResource(R.string.overview_status_upload_waiting) to colors.onSurfaceVariant
          }
          OverviewRowStatus.PROOF_SENT -> {
            Dot(AroundTheme.colors.accentText)
            val sent =
                sender?.name?.let { stringResource(R.string.overview_status_proof_sent_by, it) }
                    ?: stringResource(R.string.overview_status_proof_sent)
            sent to colors.onSurfaceVariant
          }
          OverviewRowStatus.COMPLETED -> {
            Check()
            val completed =
                completedOn?.let { stringResource(R.string.overview_status_completed_on, it) }
                    ?: stringResource(R.string.overview_status_completed)
            completed to colors.onSurface
          }
          OverviewRowStatus.PROOF_REJECTED -> {
            Dot(colors.error)
            stringResource(R.string.overview_status_proof_rejected) to colors.error
          }
          OverviewRowStatus.PROOF_NOT_SENT -> {
            Dot(colors.error)
            stringResource(R.string.overview_status_proof_not_sent) to colors.error
          }
        }
    Text(
        text.uppercase(currentLocale()),
        color = color,
        style = AroundTextStyles.Label,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
  }
}

/** The status's dot, in [color]. */
@Composable
private fun Dot(color: Color) {
  Box(Modifier.size(DOT_SIZE).background(color, AroundPillShape))
}

/** The status's cloud with an arrow up, on the accent colour. */
@Composable
private fun CloudUpload() {
  Icon(
      painterResource(R.drawable.ic_cloud_upload),
      contentDescription = null,
      Modifier.size(CHECK_SIZE),
      tint = AroundTheme.colors.accentText,
  )
}

/** The status's check, on the tertiary colour. */
@Composable
private fun Check() {
  Icon(
      painterResource(R.drawable.ic_check),
      contentDescription = null,
      Modifier.size(CHECK_SIZE),
      tint = MaterialTheme.colorScheme.tertiary,
  )
}

/**
 * The slot in a pill on the background colour: the day, "Today" or a date such as "Fri, Jan 15",
 * always followed by the time, e.g. "Today · 15:30" or "Fri, Jan 15 · 8:00 AM".
 */
@Composable
private fun Slot(slotStart: Long, clock: Clock) {
  val colors = MaterialTheme.colorScheme
  val formats = rememberSlotFormats(clock.zone)
  val day =
      if (Instant.ofEpochMilli(slotStart).atZone(clock.zone).toLocalDate() == LocalDate.now(clock))
          stringResource(R.string.overview_slot_today)
      else formats.day.format(Date(slotStart))
  val time = formats.time.format(Date(slotStart))
  Row(
      Modifier.background(colors.background, AroundPillShape)
          .padding(horizontal = AroundSpacing.CompactGap, vertical = SLOT_VERTICAL_PADDING),
      horizontalArrangement = Arrangement.spacedBy(STATUS_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
        painterResource(R.drawable.ic_clock),
        contentDescription = null,
        Modifier.size(SLOT_ICON_SIZE),
        tint = colors.onSurface,
    )
    OneLine(
        stringResource(R.string.overview_slot, day, time),
        C.Tag.OVERVIEW_ROW_SLOT,
        AroundTextStyles.Badge,
        colors.onSurface,
    )
  }
}

/**
 * The day [row] was completed, e.g. "Jan 15, 2027", in [clock]'s zone; null unless known. The
 * format is kept while the locale and zone hold, as [rememberSlotFormats] does for slots.
 */
@Composable
private fun completedOn(row: OverviewRow, clock: Clock): String? {
  val locale = currentLocale()
  val format = remember(locale, clock.zone) { slotFormat(COMPLETED_SKELETON, locale, clock.zone) }
  return row.completedAt?.let { format.format(Date(it)) }
}

/** The [SlotFormats] for the phone's locale and clock setting, in [zone], kept while they hold. */
@Composable
internal fun rememberSlotFormats(zone: ZoneId): SlotFormats {
  val locale = currentLocale()
  val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
  return remember(locale, is24Hour, zone) { SlotFormats(locale, is24Hour, zone) }
}

/**
 * The day and time formats of a slot, for the phone's [locale] and clock setting, in [zone]. The
 * chat uses them too, for its days and message times.
 */
internal class SlotFormats(locale: Locale, is24Hour: Boolean, zone: ZoneId) {
  /** The day of a slot, e.g. "Fri, Jan 15". */
  val day: IcuDateFormat = slotFormat(DAY_SKELETON, locale, zone)
  /** The time of a slot, on the phone's 12 or 24 hour clock. */
  val time: IcuDateFormat = slotFormat(if (is24Hour) HOURS_24 else HOURS_12, locale, zone)
}

/**
 * The format Android picks for [skeleton] in [locale], writing times in [zone]. It uses Android's
 * ICU formatter, which reads every pattern letter Android returns; java.time does not, e.g. the day
 * period of Traditional Chinese on the 12-hour clock on some Android versions.
 */
internal fun slotFormat(skeleton: String, locale: Locale, zone: ZoneId): IcuDateFormat =
    IcuDateFormat.getInstanceForSkeleton(skeleton, locale).also {
      // Through java.util first, so that java.time's "Z" becomes ICU's "UTC"
      it.timeZone = IcuTimeZone.getTimeZone(TimeZone.getTimeZone(zone).id)
    }

/** A muted line of [text] after a small [icon], cut off with an ellipsis. */
@Composable
private fun Detail(@DrawableRes icon: Int, text: String, tag: String) {
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(DETAIL_ICON_SIZE), color)
    OneLine(text, tag, AroundTextStyles.Caption, color)
  }
}

/** [text] on one line, cut off with an ellipsis, as a row's detail line, tagged [tag]. */
@Composable
internal fun OneLine(
    text: String,
    tag: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
  Text(
      text,
      modifier.testTag(tag),
      color = color,
      style = style,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
  )
}

/** The weekday, day and month, in the order of the device's language. */
private const val DAY_SKELETON = "EEEdMMM"
/** The day a quest was completed, with its year, as the history goes back further. */
internal const val COMPLETED_SKELETON = "yMMMd"
/** Hours and minutes on the 24-hour clock, or the 12-hour one with AM/PM, as the phone is set. */
private const val HOURS_24 = "Hm"
private const val HOURS_12 = "hm"
private const val TITLE_MAX_LINES = 2
private val CARD_ELEVATION = 10.dp
private val AVATAR_SIZE = 52.dp
private val INFO_SPACING = 3.dp
private val REWARD_TOP = 3.dp
private val STATUS_GAP = 6.dp
private val DOT_SIZE = 8.dp
private val CHECK_SIZE = 12.dp
private val SLOT_VERTICAL_PADDING = 6.dp
private val SLOT_ICON_SIZE = 14.dp
private val DETAIL_ICON_SIZE = 13.dp
private val PROOF_BUTTON_MIN_HEIGHT = 52.dp
private val PROOF_BUTTON_BORDER = 1.dp

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OverviewQuestRowPreview() {
  AroundAppTheme {
    Box(
        Modifier.background(MaterialTheme.colorScheme.background).padding(AroundSpacing.ExtraLarge)
    ) {
      OverviewQuestRow(
          OverviewRow(
              reservationId = "reservation-1",
              questId = "fox",
              venueId = "cafe",
              questTitle = "Find the hidden fox",
              reward = Reward.FreeItem("croissant", specifics = null),
              venueName = "Café Lumière",
              address = "Rue de Bourg 12",
              avatar = VenueAvatar.Initials("CL"),
              slotStart = System.currentTimeMillis(),
              partySize = 3,
              status = OverviewRowStatus.APPROVED,
          ),
          onClick = {},
          onCancel = {},
      )
    }
  }
}
