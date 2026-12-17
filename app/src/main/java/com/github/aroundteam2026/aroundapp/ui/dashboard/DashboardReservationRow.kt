// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.dashboard

import android.content.res.Configuration
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.ConfirmDialog
import com.github.aroundteam2026.aroundapp.ui.ConfirmDialogTexts
import com.github.aroundteam2026.aroundapp.ui.ProfilePhoto
import com.github.aroundteam2026.aroundapp.ui.profileAvatarOutline
import com.github.aroundteam2026.aroundapp.ui.quest.initialsOf
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonLabel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.CompactButton
import com.github.aroundteam2026.aroundapp.ui.theme.DISABLED_ALPHA
import com.github.aroundteam2026.aroundapp.ui.tutorial.testTagAndTarget
import java.time.Clock
import kotlinx.coroutines.delay

/**
 * One reservation on the venue dashboard, as the Figma component `Reservation row`: the quest's
 * title and when it was requested, then the party, led by the explorer who reserved.
 *
 * A pending reservation ends with Decline and Approve; an approved one shows an "Approved" pill
 * instead. While the reservation has an [DashboardReservation.approveBlock], Approve is disabled
 * and the reason is shown under the buttons; Decline stays enabled. An approved one whose party is
 * now below its quest's size, [DashboardReservation.shortOfSize], says how many to expect, as the
 * Figma component `S8 · Reservation row · approved, short`. An approved one whose chat is open,
 * [DashboardReservation.chatOpen], ends with "Message the party", as the S9 frame "Dashboard · chat
 * icon and Message the party". Reservations have no visit time yet, so no slot is shown.
 *
 * Neither answer can be undone, so Decline and Approve each ask first (#1093).
 *
 * @param reservation The reservation to draw.
 * @param onDecline Declines it, once the venue confirms; only a pending reservation offers it.
 * @param onApprove Approves it, once the venue confirms; only a pending reservation offers it.
 * @param onMessageParty Opens its chat; only an approved reservation whose chat is open offers it,
 *   and it works offline too.
 * @param saving Whether its answer is being saved: both buttons are disabled meanwhile, so the
 *   venue can't answer twice.
 * @param offline Whether the device is offline: both buttons are disabled, since answering needs a
 *   connection. The dashboard shows why, once, above the rows.
 * @param clock Tells how long ago it was requested; read again each time the minute shown changes,
 *   so a dashboard left open keeps up.
 */
@Composable
internal fun DashboardReservationRow(
    reservation: DashboardReservation,
    onDecline: () -> Unit,
    onApprove: () -> Unit,
    modifier: Modifier = Modifier,
    onMessageParty: () -> Unit = {},
    saving: Boolean = false,
    offline: Boolean = false,
    clock: Clock = Clock.systemDefaultZone(),
) {
  val colors = MaterialTheme.colorScheme
  val now = rememberNow(reservation.requestedAt, clock)
  var asking by rememberSaveable { mutableStateOf<Answer?>(null) }
  val canDecline = !saving && !offline
  val canApprove = canDecline && reservation.approveBlock == null
  val allowed = { answer: Answer -> if (answer == Answer.APPROVE) canApprove else canDecline }
  // Offline, saving or blocked, confirming does nothing: the dialog closes, and stays closed once
  // answering is possible again, rather than coming back on its own
  LaunchedEffect(canDecline, canApprove) { if (asking?.let(allowed) == false) asking = null }
  Column(
      modifier
          .fillMaxWidth()
          .clip(MaterialTheme.shapes.large)
          .background(colors.surface)
          .padding(AroundSpacing.Large)
          .testTag("${C.Tag.DASHBOARD_ROW}_${reservation.reservationId}"),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
      Text(
          reservation.questTitle ?: stringResource(R.string.dashboard_unknown_quest),
          Modifier.testTag(C.Tag.DASHBOARD_ROW_TITLE),
          color = colors.onSurface,
          style = AroundTextStyles.RowTitle,
          maxLines = TITLE_MAX_LINES,
          overflow = TextOverflow.Ellipsis,
      )
      Text(
          requestedText(reservation.requestedAt, now),
          Modifier.testTag(C.Tag.DASHBOARD_ROW_REQUESTED),
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Small,
          maxLines = 1,
      )
    }
    Party(reservation)
    reservation.shortOfSize?.let {
      Text(
          stringResource(R.string.dashboard_party_short, reservation.partySize, it),
          Modifier.fillMaxWidth().testTag(C.Tag.DASHBOARD_ROW_PARTY_SHORT),
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Caption,
      )
    }
    if (reservation.chatOpen) MessagePartyButton(onMessageParty)
    if (!reservation.approved) {
      // As tall as the taller button, so a label that wraps in one doesn't leave the pair uneven
      Row(
          Modifier.height(IntrinsicSize.Min),
          horizontalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
      ) {
        RowButton(
            R.string.dashboard_decline,
            R.drawable.ic_decline,
            background = colors.background,
            content = colors.onSurface,
            tag = C.Tag.DASHBOARD_ROW_DECLINE,
            enabled = canDecline,
            onClick = { asking = Answer.DECLINE },
        )
        RowButton(
            R.string.dashboard_approve,
            R.drawable.ic_approve,
            background = colors.primary,
            content = colors.onPrimary,
            tag = C.Tag.DASHBOARD_ROW_APPROVE,
            enabled = canApprove,
            onClick = { asking = Answer.APPROVE },
        )
      }
      reservation.approveBlock?.let {
        Text(
            approveBlockText(it),
            Modifier.fillMaxWidth().testTag(C.Tag.DASHBOARD_ROW_APPROVE_BLOCKED),
            color = colors.onSurfaceVariant,
            style = AroundTextStyles.Caption,
        )
      }
      // Hidden at once, before the effect above forgets it
      asking?.takeIf(allowed)?.let { answer ->
        AnswerDialog(answer, reservation.explorerName, onClose = { asking = null }) {
          if (answer == Answer.DECLINE) onDecline() else onApprove()
        }
      }
    }
  }
}

/** An answer to a pending reservation, and the words of the dialog asking before it. */
private enum class Answer(
    @StringRes val title: Int,
    @StringRes val text: Int,
    @StringRes val confirm: Int,
    @StringRes val keep: Int,
    val confirmTag: String,
    val keepTag: String,
    val destructive: Boolean,
) {
  DECLINE(
      R.string.dashboard_decline_title,
      R.string.dashboard_decline_text,
      R.string.dashboard_decline,
      R.string.dashboard_decline_keep,
      C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM,
      C.Tag.DASHBOARD_ROW_DECLINE_KEEP,
      destructive = true,
  ),
  APPROVE(
      R.string.dashboard_approve_title,
      R.string.dashboard_approve_text,
      R.string.dashboard_approve,
      R.string.dashboard_approve_keep,
      C.Tag.DASHBOARD_ROW_APPROVE_CONFIRM,
      C.Tag.DASHBOARD_ROW_APPROVE_KEEP,
      destructive = false,
  ),
}

/**
 * Asks before giving [answer] to the party of [explorerName], or of "this explorer" when their
 * profile can't be read: [onConfirm] once confirmed; both buttons [onClose].
 */
@Composable
private fun AnswerDialog(
    answer: Answer,
    explorerName: String?,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
) {
  val name = explorerName ?: stringResource(R.string.dashboard_answer_unknown_explorer)
  ConfirmDialog(
      ConfirmDialogTexts(
          title = stringResource(answer.title),
          text = stringResource(answer.text, name),
          confirm = stringResource(answer.confirm),
          keep = stringResource(answer.keep),
      ),
      onConfirm = onConfirm,
      onDismiss = onClose,
      confirmTag = answer.confirmTag,
      keepTag = answer.keepTag,
      destructive = answer.destructive,
  )
}

/** Why Approve is disabled, e.g. "Needs 2 more explorers before you can approve". */
@Composable
private fun approveBlockText(block: ApproveBlock): String =
    when (block) {
      is ApproveBlock.TooFew ->
          pluralStringResource(R.plurals.dashboard_approve_needs_more, block.missing, block.missing)
      is ApproveBlock.TooMany ->
          pluralStringResource(
              R.plurals.dashboard_approve_too_many,
              block.joined,
              block.joined,
              block.size,
          )
      ApproveBlock.QuestMissing -> stringResource(R.string.dashboard_approve_quest_missing)
    }

/**
 * The [clock]'s time, read again when the minute since [requestedAt] changes, so "Requested … ago"
 * (or a proof's "sent … ago") moves on while the row stays on screen instead of keeping the time it
 * was first drawn at.
 */
@Composable
internal fun rememberNow(requestedAt: Long, clock: Clock): Long =
    produceState(clock.millis(), requestedAt, clock) {
          while (true) {
            val elapsed = (value - requestedAt).coerceAtLeast(0)
            delay(DateUtils.MINUTE_IN_MILLIS - elapsed % DateUtils.MINUTE_IN_MILLIS)
            value = clock.millis()
          }
        }
        .value

/**
 * How long before [now] [time] was, e.g. "12 min. ago" in the phone's language, or null under a
 * minute, which reads better as "just now" than "0 min. ago".
 */
internal fun timeAgo(time: Long, now: Long): String? =
    if (now - time < DateUtils.MINUTE_IN_MILLIS) null
    else
        DateUtils.getRelativeTimeSpanString(
                time,
                now,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            )
            .toString()

/** "Requested 12 min. ago", or "Requested just now" under a minute. */
@Composable
private fun requestedText(requestedAt: Long, now: Long): String =
    timeAgo(requestedAt, now)?.let { stringResource(R.string.dashboard_requested, it) }
        ?: stringResource(R.string.dashboard_requested_just_now)

/**
 * The party: its first members' avatars, the explorer who reserved with a "Leader" tag when others
 * come along, then who else is in it and its size, e.g. "with Lea M., Max K. · 3 of 4 joined". An
 * approved reservation ends the line with its "Approved" pill.
 */
@Composable
private fun Party(reservation: DashboardReservation) {
  val colors = MaterialTheme.colorScheme
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val name = reservation.explorerName ?: stringResource(R.string.dashboard_unknown_explorer)
    Avatars(reservation)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
      Row(
          horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            name,
            Modifier.weight(1f, fill = false).testTag(C.Tag.DASHBOARD_ROW_EXPLORER),
            color = colors.onSurface,
            style = AroundTextStyles.FieldLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (reservation.partySize > 1) LeaderTag()
      }
      Text(
          partyText(reservation),
          Modifier.testTag(C.Tag.DASHBOARD_ROW_PARTY),
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Caption,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
    if (reservation.approved) ApprovedPill()
  }
}

/**
 * Who else is in the party and its size: "with Lea M., Max K. +2 · 5 of 6 joined", naming at most
 * [NAMED_OTHERS] members after the leader and counting the rest, those without a name included. The
 * size is "6 joined · at least 4" for a quest that takes at least a group, "Party of 5" for one
 * that takes explorers alone too, or "Solo visit · Party of 1" for a lone explorer.
 */
@Composable
private fun partyText(reservation: DashboardReservation): String {
  val others = reservation.members.drop(1)
  val named = others.mapNotNull { it.name }.take(NAMED_OTHERS)
  val unnamed = others.size - named.size
  val with =
      if (others.isEmpty()) null
      else {
        val more =
            if (unnamed > 0) stringResource(R.string.dashboard_more_explorers, unnamed) else ""
        // "with +1" when none of the others can be named
        stringResource(R.string.dashboard_party_with, "${named.joinToString(", ")} $more".trim())
      }
  val group = reservation.groupSize
  val size =
      when {
        group != null ->
            pluralStringResource(
                if (reservation.exactGroupSize) R.plurals.dashboard_party_joined_of
                else R.plurals.dashboard_party_joined_at_least,
                reservation.partySize,
                reservation.partySize,
                group,
            )
        reservation.partySize == 1 -> stringResource(R.string.dashboard_party_solo)
        else ->
            pluralStringResource(
                R.plurals.dashboard_party_size,
                reservation.partySize,
                reservation.partySize,
            )
      }
  return with?.let { stringResource(R.string.dashboard_party_with_size, it, size) } ?: size
}

/**
 * The first [MAX_AVATARS] members, overlapping, the leader on top on the primary colour, then "+N"
 * for the rest. A party not read yet shows the leader's initials alone. The texts beside them name
 * the party, so screen readers skip the avatars.
 */
@Composable
private fun Avatars(reservation: DashboardReservation) {
  val colors = MaterialTheme.colorScheme
  val members = reservation.members.ifEmpty { listOf(DashboardMember(reservation.explorerName)) }
  val shown = members.take(MAX_AVATARS)
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Box {
      shown.forEachIndexed { index, member ->
        val leader = index == 0
        Avatar(
            // The leader's name may only be stored with the reservation
            member.copy(name = if (leader) reservation.explorerName else member.name),
            background = if (leader) colors.primary else colors.tertiary,
            content = if (leader) colors.onPrimary else colors.onTertiary,
            modifier =
                Modifier.padding(start = (AVATAR_SIZE - AVATAR_OVERLAP) * index)
                    .zIndex((shown.size - index).toFloat()),
        )
      }
    }
    if (members.size > MAX_AVATARS) {
      Text(
          stringResource(R.string.dashboard_more_explorers, members.size - MAX_AVATARS),
          Modifier.testTag(C.Tag.DASHBOARD_ROW_MORE),
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Label,
          maxLines = 1,
      )
    }
  }
}

/** [member]'s picture, or else their initials on [background], ringed with the row's colour. */
@Composable
private fun Avatar(
    member: DashboardMember,
    background: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
  val picture = member.picture
  Box(
      modifier
          .size(AVATAR_SIZE)
          .border(AVATAR_RING, MaterialTheme.colorScheme.surface, AroundPillShape)
          .padding(AVATAR_RING)
          .clip(AroundPillShape)
          .background(background)
          .then(if (picture == null) Modifier.profileAvatarOutline() else Modifier)
          .clearAndSetSemantics {
            testTag =
                if (picture != null) C.Tag.DASHBOARD_ROW_PICTURE else C.Tag.DASHBOARD_ROW_INITIALS
          },
      contentAlignment = Alignment.Center,
  ) {
    if (picture != null) {
      ProfilePhoto(picture, Modifier.fillMaxSize())
    } else {
      Text(
          member.name?.let(::initialsOf) ?: stringResource(R.string.dashboard_unknown_initials),
          color = content,
          style = AroundTextStyles.Label,
          maxLines = 1,
      )
    }
  }
}

/** A crown and "Leader", in the accent colour, on the background colour. */
@Composable
private fun LeaderTag() {
  val accent = AroundTheme.colors.accentText
  Row(
      Modifier.background(MaterialTheme.colorScheme.background, AroundPillShape)
          .padding(
              start = LEADER_START,
              end = LEADER_END,
              top = LEADER_VERTICAL,
              bottom = LEADER_VERTICAL,
          )
          .testTag(C.Tag.DASHBOARD_ROW_LEADER),
      horizontalArrangement = Arrangement.spacedBy(LEADER_ICON_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
        painterResource(R.drawable.ic_crown),
        contentDescription = null,
        Modifier.width(CROWN_WIDTH).height(CROWN_HEIGHT),
        tint = accent,
    )
    Text(stringResource(R.string.dashboard_leader), color = accent, style = LEADER_STYLE)
  }
}

/** A check and "Approved", on the tertiary colour. */
@Composable
private fun ApprovedPill() {
  val colors = MaterialTheme.colorScheme
  Row(
      Modifier.background(colors.tertiary, AroundPillShape)
          .padding(start = PILL_START, end = PILL_END, top = PILL_VERTICAL, bottom = PILL_VERTICAL)
          .testTag(C.Tag.DASHBOARD_ROW_APPROVED),
      horizontalArrangement = Arrangement.spacedBy(PILL_ICON_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
        painterResource(R.drawable.ic_check),
        contentDescription = null,
        Modifier.size(PILL_ICON_SIZE),
        tint = colors.onTertiary,
    )
    Text(
        stringResource(R.string.dashboard_approved),
        color = colors.onTertiary,
        style = AroundTextStyles.Badge,
    )
  }
}

/** "Message the party", across the row, lilac with the chat icon, as in the S9 frame. */
@Composable
private fun MessagePartyButton(onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  CompactButton {
    Button(
        onClick = onClick,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = MESSAGE_BUTTON_HEIGHT)
                .testTag(C.Tag.DASHBOARD_ROW_MESSAGE),
        shape = MaterialTheme.shapes.small,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ),
        contentPadding = PaddingValues(horizontal = AroundSpacing.Small),
    ) {
      Icon(
          painterResource(R.drawable.ic_chat),
          contentDescription = null,
          Modifier.size(MESSAGE_ICON_SIZE),
      )
      AroundButtonLabel(
          stringResource(R.string.dashboard_message_party),
          Modifier.padding(start = MESSAGE_ICON_GAP),
          style = AroundTextStyles.Subtitle,
      )
    }
  }
}

/**
 * One of the pending row's two buttons, sharing the row's width and height with the other.
 * Disabled, it keeps its colours, faded.
 *
 * @param icon drawn at its own size, centred on a 12 dp slot: draw it at Figma's size, as
 *   `ic_decline` and `ic_approve` are.
 */
@Composable
private fun RowScope.RowButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    background: Color,
    content: Color,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
  // 44 dp, as in Figma, rather than Material's 48 dp touch target, until a label wraps
  CompactButton {
    Button(
        onClick = onClick,
        modifier =
            Modifier.weight(1f)
                .fillMaxHeight()
                .heightIn(min = ROW_BUTTON_HEIGHT)
                .testTagAndTarget(tag),
        enabled = enabled,
        shape = AroundPillShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = background,
                contentColor = content,
                disabledContainerColor = background.copy(alpha = DISABLED_ALPHA),
                disabledContentColor = content.copy(alpha = DISABLED_ALPHA),
            ),
        contentPadding = PaddingValues(horizontal = AroundSpacing.Small),
    ) {
      // Each icon keeps its own size, centred on Figma's 12 dp: Approve's tick spills 1 dp past it
      // with its round ends, as in Figma, rather than shrinking to fit
      Icon(
          painterResource(icon),
          contentDescription = null,
          Modifier.size(BUTTON_ICON_SLOT).wrapContentSize(unbounded = true),
      )
      AroundButtonLabel(
          stringResource(label),
          Modifier.padding(start = BUTTON_ICON_GAP),
          style = AroundTextStyles.Subtitle,
      )
    }
  }
}

private const val TITLE_MAX_LINES = 2
private const val MAX_AVATARS = 3
private const val NAMED_OTHERS = 2
private val TEXT_GAP = 2.dp
private val AVATAR_SIZE = 32.dp
private val AVATAR_RING = 2.5.dp
private val AVATAR_OVERLAP = 8.dp
private val LEADER_START = 6.dp
private val LEADER_END = 7.dp
private val LEADER_VERTICAL = 2.dp
private val LEADER_ICON_GAP = 3.dp
private val CROWN_WIDTH = 12.dp
private val CROWN_HEIGHT = 8.dp
// Figma's "Leader" tag is 10 sp, one step under the app's smallest label
private val LEADER_STYLE = AroundTextStyles.Label.copy(fontSize = 10.sp)
private val PILL_START = 9.dp
private val PILL_END = 11.dp
private val PILL_VERTICAL = 5.dp
private val PILL_ICON_GAP = 5.dp
private val PILL_ICON_SIZE = 10.dp

/** The height of Decline and Approve, as in Figma, unless a label wraps. */
internal val ROW_BUTTON_HEIGHT = 44.dp

private val BUTTON_ICON_SLOT = 12.dp
private val BUTTON_ICON_GAP = 6.dp

/** The height of "Message the party", unless its label wraps. */
internal val MESSAGE_BUTTON_HEIGHT = 40.dp

private val MESSAGE_ICON_SIZE = 18.dp
private val MESSAGE_ICON_GAP = 8.dp

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DashboardReservationRowPreview() {
  val now = System.currentTimeMillis()
  AroundAppTheme {
    Column(
        Modifier.background(AroundTheme.colors.panel).padding(AroundSpacing.ExtraLarge),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
    ) {
      DashboardReservationRow(
          DashboardReservation(
              reservationId = "too-small",
              questTitle = "Find the hidden fox",
              explorerName = "Yusuf S.",
              partySize = 3,
              requestedAt = now - 12 * DateUtils.MINUTE_IN_MILLIS,
              approved = false,
              approveBlock = ApproveBlock.TooFew(1),
              members = membersNamed("Yusuf S.", "Lea M.", "Max K."),
              groupSize = 4,
          ),
          onDecline = {},
          onApprove = {},
      )
      DashboardReservationRow(
          DashboardReservation(
              reservationId = "pending",
              questTitle = "Brunch for six",
              explorerName = "Nora B.",
              partySize = 6,
              requestedAt = now - 30 * DateUtils.MINUTE_IN_MILLIS,
              approved = false,
              members = membersNamed("Nora B.", "Elif T.", "Sam R.", "Ana P.", "Tom L.", "Ida K."),
              groupSize = 6,
              exactGroupSize = true,
          ),
          onDecline = {},
          onApprove = {},
      )
      DashboardReservationRow(
          DashboardReservation(
              reservationId = "approved",
              questTitle = "Find the hidden fox",
              explorerName = "Camille D.",
              partySize = 1,
              requestedAt = now - 3 * DateUtils.HOUR_IN_MILLIS,
              approved = true,
              chatOpen = true,
              members = membersNamed("Camille D."),
          ),
          onDecline = {},
          onApprove = {},
      )
    }
  }
}

private fun membersNamed(vararg names: String) = names.map { DashboardMember(it) }
