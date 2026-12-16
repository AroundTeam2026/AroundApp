// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_HALF
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.quest.isValidAt
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.OfflineHint
import com.github.aroundteam2026.aroundapp.ui.SegmentedSwitch
import com.github.aroundteam2026.aroundapp.ui.SwitchSegment
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.overview.slotFormat
import com.github.aroundteam2026.aroundapp.ui.proof.ProofPhotoViewer
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.CancelReservationAction
import com.github.aroundteam2026.aroundapp.ui.quest.CancelStatus
import com.github.aroundteam2026.aroundapp.ui.quest.QuestAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.QuestChips
import com.github.aroundteam2026.aroundapp.ui.quest.RadiusMap
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.currentLocale
import com.github.aroundteam2026.aroundapp.ui.quest.offlineCancelHint
import com.github.aroundteam2026.aroundapp.ui.quest.rewardText
import com.github.aroundteam2026.aroundapp.ui.review.ProofPhoto
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.aroundTextButtonColors
import java.time.Clock
import java.util.Date

/**
 * The whole of [quest], as the Figma frame "Quest details": the venue, the quest's title and chips,
 * then a card for each part of it, over a bar that stays in place to accept the quest or, once it
 * is accepted, to cancel the reservation, or leave the party of one someone else made, after
 * asking. Once the venue approved the reservation, the bar offers to submit the proof, and once it
 * is sent, cards under the title say where it stands and show what was sent; once the venue
 * approved it, nothing on the screen asks for a proof any more. The explorer who created the
 * reservation finds its party code on the party card, to copy or share with friends while they can
 * still join. The rows only fit part of a quest, so this is where the rest is read.
 *
 * @param state The venue's page, for the venue and how accepting and cancelling stand.
 * @param quest The quest to show.
 * @param onBack Called by the back arrow and system back.
 * @param onAccept Accepts the quest.
 * @param onCancel Cancels the quest's reservation, or leaves its party, once confirmed.
 * @param clock Tells whether the reward has expired, and the time zone its expiry is written in.
 * @param onSubmitProof Opens the proof form of the approved reservation with the given id.
 * @param onRetryProofPhoto Downloads the photo of the party's proof again, after it failed.
 * @param showOfflineBanner Shows the offline banner under the top bar, as the shell says the device
 *   is offline. Offline with a reservation to cancel, that slot says instead that cancelling, or
 *   leaving the party, needs a connection, so the explorer sees one offline card, not two.
 * @param chat Shows the chat of the approved reservation with the given id. Once the venue approved
 *   the reservation, a Details | Messages switch appears under the top bar, and Messages shows this
 *   in place of the details; Back from Messages returns to Details. Null, as in previews, means no
 *   switch.
 */
@Composable
fun QuestDetailsScreen(
    state: VenuePageUiState,
    quest: VenuePageQuest,
    onBack: () -> Unit,
    onAccept: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
    onSubmitProof: (reservationId: String) -> Unit = {},
    onRetryProofPhoto: () -> Unit = {},
    showOfflineBanner: Boolean = false,
    chat: (@Composable (reservationId: String) -> Unit)? = null,
) {
  val chatReservationId = state.chatReservationId.takeIf { chat != null }
  var tab by rememberSaveable(chatReservationId) { mutableStateOf(QuestDetailsTab.DETAILS) }
  // Back from Messages goes to Details first, as from a screen of its own
  BackHandler { if (tab == QuestDetailsTab.MESSAGES) tab = QuestDetailsTab.DETAILS else onBack() }
  Column(
      modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .testTag(C.Tag.QUEST_DETAIL_SCREEN)
  ) {
    VenuePageTopBar(onBack, R.string.quest_detail_title)
    if (chatReservationId != null) QuestDetailsTabs(tab) { tab = it }
    OfflineCard(state, showOfflineBanner)
    if (chatReservationId != null && tab == QuestDetailsTab.MESSAGES) {
      Box(Modifier.weight(1f).fillMaxWidth()) { chat?.invoke(chatReservationId) }
      return@Column
    }
    Column(
        Modifier.weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                start = AroundSpacing.ScreenHorizontal,
                end = AroundSpacing.ScreenHorizontal,
                bottom = AroundSpacing.ExtraLarge,
            ),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
    ) {
      Header(state, quest)
      state.proof?.let {
        ProofStatusCard(
            it,
            state.venueName,
            state.proofSender,
            quest.reward?.takeIf { r -> r.isValidAt(clock.millis()) },
        )
        SentProofCard(it.proof, state.proofPhoto, quest.title, onRetryProofPhoto)
      }
      if (quest.description.isNotBlank()) {
        Card(R.drawable.ic_info, R.string.quest_detail_about) {
          CardText(quest.description, C.Tag.QUEST_DETAIL_DESCRIPTION)
        }
      }
      if (quest.requirements.isNotBlank()) Requirements(quest.requirements)
      quest.reward?.let { RewardCard(it, clock) }
      PartyCard(
          quest,
          // Before the explorer accepts, nobody is in the party yet
          joined = state.acceptedParties[quest.questId] ?: 0,
          code = state.partyCode,
          venueName = state.venueName,
          members = state.members,
      )
      // An approved proof is final, so nothing asks for one any more (#1067)
      val completed = state.proof?.status == CompletionStatus.APPROVED
      if (!completed) {
        ProofCard(quest.proofType)
        RadiusCard(state, quest)
      }
    }
    val cancelAction: @Composable ColumnScope.() -> Unit = {
      CancelReservationAction(
          state.cancelStatus,
          state.venueName,
          onCancel,
          offline = state.offline,
          horizontalAlignment = Alignment.CenterHorizontally,
          leave = state.leavesParty == true,
          // The card under the top bar already says why
          showOfflineHint = false,
      )
    }
    QuestActionBar(
        state,
        onAccept,
        onSubmitProof,
        // Without the explorer's membership, neither cancelling nor leaving is known to be safe
        footer = cancelAction.takeIf { state.leavesParty != null },
    )
  }
}

/** The two parts of Quest details once its reservation is approved: the quest, and its chat. */
private enum class QuestDetailsTab {
  DETAILS,
  MESSAGES,
}

/** The Details | Messages switch of the Figma frames: a pill, the picked half filled purple. */
@Composable
private fun QuestDetailsTabs(selected: QuestDetailsTab, onSelect: (QuestDetailsTab) -> Unit) {
  SegmentedSwitch(
      listOf(
          SwitchSegment(
              QuestDetailsTab.DETAILS,
              R.string.quest_detail_tab_details,
              C.Tag.QUEST_DETAIL_TAB_DETAILS,
          ),
          SwitchSegment(
              QuestDetailsTab.MESSAGES,
              R.string.quest_detail_tab_messages,
              C.Tag.QUEST_DETAIL_TAB_MESSAGES,
          ),
      ),
      selected,
      onSelect,
      AroundTextStyles.Button,
      verticalPadding = AroundSpacing.Medium,
      horizontalPadding = AroundSpacing.Small,
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = AroundSpacing.ScreenHorizontal)
              .background(AroundTheme.colors.panel, AroundPillShape)
              .padding(AroundSpacing.ExtraSmall),
      fillWidth = true,
  )
}

/**
 * The one offline card under the top bar, as in Figma: offline with a reservation to cancel, the
 * hint that cancelling it needs a connection; else, with [showOfflineBanner], the app-wide banner.
 */
@Composable
private fun OfflineCard(state: VenuePageUiState, showOfflineBanner: Boolean) {
  val modifier =
      Modifier.padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium)
  // Null without a reservation to cancel or leave, as then there's no button to explain
  val leave = state.leavesParty
  val cancelBlocked =
      state.offline && leave != null && state.cancelStatus != CancelStatus.CANCELLING
  when {
    cancelBlocked -> OfflineHint(offlineCancelHint(leave == true), modifier)
    showOfflineBanner -> OfflineBanner(modifier)
  }
}

/** The venue's avatar, name and, when it gave one, address, above the quest's title and chips. */
@Composable
private fun Header(state: VenuePageUiState, quest: VenuePageQuest) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Column(
      Modifier.padding(bottom = AroundSpacing.SegmentGap),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      state.avatar?.let { QuestAvatar(it, venueAvatarStyle().copy(size = AVATAR_SIZE)) }
      Column(verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
        Text(
            state.venueName,
            Modifier.testTag(C.Tag.QUEST_DETAIL_VENUE_NAME),
            color = muted,
            style = AroundTextStyles.Caption,
        )
        state.address?.let { address ->
          IconLine(R.drawable.ic_address_pin, address, C.Tag.QUEST_DETAIL_VENUE_ADDRESS)
        }
      }
    }
    Text(
        quest.title,
        Modifier.semantics { heading() }.testTag(C.Tag.QUEST_DETAIL_TITLE),
        color = MaterialTheme.colorScheme.onSurface,
        style = AroundTextStyles.QuestTitle,
    )
    QuestChips(
        quest.reward,
        quest.minPartySize,
        distanceMeters = null,
        venueQuestChipStyle(),
        exactPartySize = quest.exactPartySize,
    )
  }
}

/**
 * Where [proof] stands, as the Figma frames "Quest details · state": waiting for [venueName], or
 * its answer, with the reason of a rejection. A waiting proof another member sent names its
 * [sender], as the frame "Quest details · proof sent by a member" does, and says anyone in the
 * party can still send a new one. A proof the server hasn't confirmed yet says it is waiting to
 * send. An approved one says how to get the [reward], null if the quest has none or it has expired.
 */
@Composable
private fun ProofStatusCard(
    proof: Completion,
    venueName: String,
    sender: ProofSender?,
    reward: Reward?,
) {
  val colors = MaterialTheme.colorScheme
  val theme = AroundTheme.colors
  val look =
      when (proof.status) {
        CompletionStatus.PENDING ->
            ProofStatusLook(
                if (proof.pendingWrite) R.drawable.ic_cloud_upload else R.drawable.ic_clock,
                R.string.quest_detail_proof_pending_label,
                when {
                  proof.pendingWrite -> stringResource(R.string.waiting_to_send)
                  sender?.name != null ->
                      stringResource(R.string.quest_detail_proof_pending_title_by, sender.name)
                  else -> stringResource(R.string.quest_detail_proof_pending_title)
                },
                when {
                  proof.pendingWrite -> stringResource(R.string.waiting_to_send_note)
                  sender == null ->
                      stringResource(R.string.quest_detail_proof_pending_text, venueName)
                  else -> stringResource(R.string.quest_detail_proof_pending_text_by, venueName)
                },
                tile = theme.lavender,
                icon = theme.accentText,
                dot = theme.accentText,
                label = colors.onSurfaceVariant,
                border = colors.outline,
            )
        CompletionStatus.APPROVED ->
            ProofStatusLook(
                R.drawable.ic_check,
                R.string.quest_detail_proof_approved_label,
                stringResource(R.string.quest_detail_proof_approved_title),
                if (reward == null)
                    stringResource(R.string.quest_detail_proof_approved_text, venueName)
                else
                    stringResource(
                        R.string.quest_detail_proof_approved_text_reward,
                        venueName,
                        sentence(rewardText(reward)),
                    ),
                tile = theme.sage,
                icon = colors.surface,
                dot = theme.sage,
                label = colors.onSurfaceVariant,
                border = null,
            )
        CompletionStatus.REJECTED ->
            ProofStatusLook(
                R.drawable.ic_proof_rejected,
                R.string.quest_detail_proof_rejected_label,
                stringResource(R.string.quest_detail_proof_rejected_title),
                proof.rejectReason.orEmpty(),
                tile = theme.panel,
                icon = colors.error,
                dot = colors.error,
                label = colors.error,
                border = colors.error,
            )
      }
  Row(
      Modifier.fillMaxWidth()
          .clip(AroundCorners.Photo)
          .background(colors.surface)
          .then(
              look.border?.let { Modifier.border(PROOF_STATUS_BORDER, it, AroundCorners.Photo) }
                  ?: Modifier
          )
          .padding(AroundSpacing.Large)
          .testTag(C.Tag.QUEST_DETAIL_PROOF_STATUS),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.InsetPadding),
  ) {
    Box(
        Modifier.size(PROOF_STATUS_TILE_SIZE).background(look.tile, AroundPillShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painterResource(look.iconRes),
          contentDescription = null,
          Modifier.size(PROOF_STATUS_ICON_SIZE),
          tint = look.icon,
      )
    }
    Column(verticalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap)) {
      Row(
          horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.size(PROOF_STATUS_DOT_SIZE).background(look.dot, AroundPillShape))
        Text(
            stringResource(look.labelRes).uppercase(currentLocale()),
            color = look.label,
            style = AroundTextStyles.Label,
        )
      }
      Text(
          look.title,
          Modifier.semantics { heading() },
          color = colors.onSurface,
          style = AroundTextStyles.CardHeading,
      )
      Text(look.text, color = colors.onSurfaceVariant, style = AroundTextStyles.RowDescription)
    }
  }
}

/**
 * What the party sent as its [proof], for every member to see, whether another member or the
 * explorer sent it: the written answer, or its [photo], with a spinner while it downloads and
 * [onRetryPhoto] once that failed. The downloaded photo opens full screen under the quest's [title]
 * when tapped.
 */
@Composable
private fun SentProofCard(
    proof: Proof,
    photo: ProofPhoto?,
    title: String,
    onRetryPhoto: () -> Unit,
) {
  val icon = if (proof is Proof.Photo) R.drawable.ic_proof_photo else R.drawable.ic_proof_text
  Card(icon, R.string.quest_detail_sent_proof) {
    when {
      proof is Proof.Text -> CardText(proof.answer, C.Tag.QUEST_DETAIL_SENT_PROOF_ANSWER)
      photo is ProofPhoto.Loaded -> SentProofPhoto(photo.image, title)
      photo == ProofPhoto.Failed -> PhotoFailed(onRetryPhoto)
      else ->
          CircularProgressIndicator(
              Modifier.align(Alignment.CenterHorizontally)
                  .testTag(C.Tag.QUEST_DETAIL_SENT_PROOF_LOADING),
              color = AroundTheme.colors.accentText,
          )
    }
  }
}

/** The party's proof [photo], which opens full screen under the quest's [title] when tapped. */
@Composable
private fun SentProofPhoto(photo: ImageBitmap, title: String) {
  var viewing by rememberSaveable { mutableStateOf(false) }
  val description = stringResource(R.string.quest_detail_sent_proof_photo)
  Image(
      photo,
      description,
      Modifier.fillMaxWidth()
          .clip(AroundCorners.Photo)
          .clickable(
              onClickLabel = stringResource(R.string.proof_viewer_open),
              role = Role.Image,
          ) {
            viewing = true
          }
          .testTag(C.Tag.QUEST_DETAIL_SENT_PROOF_PHOTO),
  )
  if (viewing) ProofPhotoViewer(photo, description, title, subtitle = null) { viewing = false }
}

/** Says the proof photo couldn't be shown, and offers to [onRetry] its download. */
@Composable
private fun ColumnScope.PhotoFailed(onRetry: () -> Unit) {
  CardText(
      stringResource(R.string.quest_detail_sent_proof_photo_failed),
      C.Tag.QUEST_DETAIL_SENT_PROOF_FAILED,
  )
  TextButton(
      onClick = onRetry,
      modifier = Modifier.align(Alignment.Start).testTag(C.Tag.QUEST_DETAIL_SENT_PROOF_RETRY),
      colors = aroundTextButtonColors(),
  ) {
    Text(stringResource(R.string.try_again))
  }
}

/** What already ends a sentence, as in the approval's notification (`proofAnswered.ts`). */
private val SENTENCE_ENDS = setOf('.', '!', '?')

/** Ends [text] with a full stop, unless it already ends a sentence, as a venue's own text may. */
private fun sentence(text: String) = if (text.lastOrNull() in SENTENCE_ENDS) text else "$text."

/** How [ProofStatusCard] draws a status: its texts and colours; no [border] means no outline. */
private class ProofStatusLook(
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
    val title: String,
    val text: String,
    val tile: Color,
    val icon: Color,
    val dot: Color,
    val label: Color,
    val border: Color?,
)

/** What explorers must do, on the one card that stands out. */
@Composable
private fun Requirements(requirements: String) {
  val colors = AroundTheme.colors
  Card(
      R.drawable.ic_check_circle,
      R.string.quest_detail_to_do,
      container = colors.lavender,
      labelColor = colors.accentText,
  ) {
    CardText(requirements, C.Tag.QUEST_DETAIL_REQUIREMENTS)
  }
}

/** The reward's chip, its details when it has any, and when it expires if it does. */
@Composable
private fun RewardCard(reward: Reward, clock: Clock) {
  Card(R.drawable.ic_gift, R.string.quest_detail_reward) {
    // The party size is on the header's chips and the party card
    QuestChips(
        reward,
        QuestLimits.MIN_PARTY_SIZE,
        distanceMeters = null,
        venueQuestChipStyle(),
        exactPartySize = false,
    )
    rewardDetails(reward)?.let { CardText(it, C.Tag.QUEST_DETAIL_REWARD_DETAILS) }
    reward.expiresAt?.let { expiresAt ->
      val locale = currentLocale()
      val format = remember(locale, clock.zone) { slotFormat(EXPIRY_SKELETON, locale, clock.zone) }
      IconLine(
          R.drawable.ic_calendar,
          stringResource(R.string.quest_detail_reward_expiry, format.format(Date(expiresAt))),
          C.Tag.QUEST_DETAIL_REWARD_EXPIRY,
      )
    }
  }
}

/**
 * How many people [quest] takes, with a seat for each. A party bigger than the quest's minimum gets
 * a seat for everyone. [joined] counts who is in: the explorer's own seat first, then the others,
 * and only empty seats while it is 0, before the explorer accepts. With a [code], the party's code
 * follows, for friends to join with; sharing it names the quest and [venueName]. Once known, the
 * [members] fill their seats with their picture or initials.
 */
@Composable
private fun PartyCard(
    quest: VenuePageQuest,
    joined: Int,
    code: String?,
    venueName: String,
    members: List<PartyMemberUi> = emptyList(),
) {
  val seats = maxOf(quest.minPartySize, joined)
  val rule =
      if (quest.exactPartySize) R.plurals.quest_detail_party_exactly
      else R.plurals.quest_detail_party_at_least
  Card(
      R.drawable.ic_user,
      R.string.quest_detail_party,
      trailing = pluralStringResource(rule, quest.minPartySize, quest.minPartySize),
      trailingTag = C.Tag.QUEST_DETAIL_PARTY_RULE,
  ) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
    ) {
      if (members.isEmpty()) {
        repeat(seats) { seat ->
          when {
            seat >= joined -> EmptySeat()
            seat == 0 -> OwnSeat()
            else -> JoinedSeat()
          }
        }
      } else {
        members.forEach { MemberSeat(it, SEAT_SIZE) }
        repeat(seats - members.size) { EmptySeat() }
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
      Text(
          pluralStringResource(R.plurals.quest_detail_party_joined, joined, joined, seats),
          Modifier.testTag(C.Tag.QUEST_DETAIL_PARTY_JOINED),
          color = MaterialTheme.colorScheme.onSurface,
          style = AroundTextStyles.FieldLabel,
      )
      if (!quest.exactPartySize) {
        Text(
            stringResource(R.string.quest_detail_party_bigger),
            Modifier.testTag(C.Tag.QUEST_DETAIL_PARTY_BIGGER),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = AroundTextStyles.Caption,
        )
      }
    }
    code?.let {
      PartyCodeBox(
          it,
          stringResource(
              R.string.quest_detail_party_code_message,
              quest.title,
              venueName,
              partyCodeShown(it),
          ),
      )
    }
  }
}

/**
 * The party's [code], as the Figma component "S5 · Party code": shown in two halves, with a button
 * that copies it and one that opens the phone's share sheet with [message].
 */
@Composable
private fun PartyCodeBox(code: String, message: String) {
  val colors = MaterialTheme.colorScheme
  val context = LocalContext.current
  val copyLabel = stringResource(R.string.quest_detail_party_code_copy)
  val shareTitle = stringResource(R.string.quest_detail_party_code_share)
  Column(
      Modifier.fillMaxWidth()
          .clip(AroundShapes.medium)
          .background(colors.surface)
          .drawBehind {
            val width = PARTY_CODE_BORDER.toPx()
            val dash = SEAT_DASH.toPx()
            drawRoundRect(
                colors.outline,
                topLeft = Offset(width / 2, width / 2),
                size = Size(size.width - width, size.height - width),
                cornerRadius = CornerRadius(PARTY_CODE_CORNER.toPx()),
                style =
                    Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
            )
          }
          .padding(AroundSpacing.InsetPadding),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
        Text(
            stringResource(R.string.quest_detail_party_code).uppercase(currentLocale()),
            color = colors.onSurfaceVariant,
            style = AroundTextStyles.Label,
        )
        Text(
            partyCodeShown(code),
            Modifier.testTag(C.Tag.QUEST_DETAIL_PARTY_CODE),
            color = colors.onSurface,
            style = AroundTextStyles.PartyCode,
        )
      }
      // A 40 dp circle, as in Figma, with Material's 48 dp touch target around it
      FilledIconButton(
          onClick = { copyPartyCode(context, copyLabel, code) },
          colors =
              IconButtonDefaults.filledIconButtonColors(
                  containerColor = AroundTheme.colors.lavender,
                  contentColor = AroundTheme.colors.accentText,
              ),
      ) {
        Icon(
            painterResource(R.drawable.ic_copy),
            contentDescription = copyLabel,
            Modifier.size(PARTY_CODE_COPY_ICON_SIZE),
            // Purple on lavender, cream on dark lavender: primary stays purple in dark mode
            tint = AroundTheme.colors.accentText,
        )
      }
    }
    Row(
        Modifier.fillMaxWidth()
            .clip(AroundShapes.small)
            .background(colors.primary)
            .clickable(role = Role.Button) { sharePartyCode(context, shareTitle, message) }
            .padding(vertical = AroundSpacing.Medium)
            .testTag(C.Tag.QUEST_DETAIL_PARTY_CODE_SHARE),
        horizontalArrangement =
            Arrangement.spacedBy(AroundSpacing.Small, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
          painterResource(R.drawable.ic_share),
          contentDescription = null,
          Modifier.size(PARTY_CODE_SHARE_ICON_SIZE),
          tint = colors.onPrimary,
      )
      Text(shareTitle, color = colors.onPrimary, style = AroundTextStyles.Button)
    }
    Text(
        stringResource(R.string.quest_detail_party_code_hint),
        color = colors.onSurfaceVariant,
        style = AroundTextStyles.Caption,
    )
  }
}

/**
 * [code] as the party card shows it, in two halves so it is easier to read out: `7KQM42` becomes
 * `7KQ M42`. Joining accepts it with or without the space.
 */
internal fun partyCodeShown(code: String): String = code.chunked(PARTY_CODE_HALF).joinToString(" ")

/**
 * Puts the party's [code] on the clipboard, under [label], as stored: without the space. Android 13
 * and later confirm a copy themselves; earlier versions show nothing, so this says so with a toast.
 */
private fun copyPartyCode(context: Context, label: String, code: String) {
  context
      .getSystemService(ClipboardManager::class.java)
      ?.setPrimaryClip(ClipData.newPlainText(label, code))
  if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
    Toast.makeText(context, R.string.quest_detail_party_code_copied, Toast.LENGTH_SHORT).show()
  }
}

/** Opens the phone's share sheet, titled [title], with [message] to send to friends. */
private fun sharePartyCode(context: Context, title: String, message: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
  context.startActivity(Intent.createChooser(send, title))
}

/** The explorer's own seat. */
@Composable
private fun OwnSeat() {
  val colors = MaterialTheme.colorScheme
  Box(
      Modifier.size(SEAT_SIZE).background(colors.primary, AroundPillShape),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        stringResource(R.string.quest_detail_party_me),
        color = colors.onPrimary,
        style = AroundTextStyles.Badge,
    )
  }
}

/** The seat of someone else who joined; the counts are all the page knows of them. */
@Composable
private fun JoinedSeat() {
  val colors = MaterialTheme.colorScheme
  Box(
      Modifier.size(SEAT_SIZE).background(colors.tertiary, AroundPillShape),
      contentAlignment = Alignment.Center,
  ) {
    SeatIcon(colors.onTertiary)
  }
}

/** An open seat: a dashed ring around a muted person. */
@Composable
private fun EmptySeat() {
  val colors = MaterialTheme.colorScheme
  val ring = colors.outline
  Box(
      Modifier.size(SEAT_SIZE)
          .drawBehind {
            val width = SEAT_RING.toPx()
            val dash = SEAT_DASH.toPx()
            drawCircle(
                ring,
                radius = (size.minDimension - width) / 2,
                style =
                    Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
            )
          }
          .testTag(C.Tag.QUEST_DETAIL_SEAT_EMPTY),
      contentAlignment = Alignment.Center,
  ) {
    SeatIcon(colors.onSurfaceVariant)
  }
}

/** The person drawn on a seat, which the party's count already reads out. */
@Composable
private fun SeatIcon(tint: Color) {
  Icon(
      painterResource(R.drawable.ic_user),
      contentDescription = null,
      Modifier.size(SEAT_ICON_SIZE),
      tint = tint,
  )
}

/** The proof explorers send to complete the quest, and what becomes of it. */
@Composable
private fun ProofCard(proofType: ProofType) {
  val (icon, text) =
      when (proofType) {
        ProofType.PHOTO -> R.drawable.ic_proof_photo to R.string.quest_detail_proof_photo
        ProofType.TEXT -> R.drawable.ic_proof_text to R.string.quest_detail_proof_text
      }
  val colors = MaterialTheme.colorScheme
  Card(icon, R.string.quest_detail_proof) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
          Modifier.size(PROOF_TILE_SIZE).background(colors.surface, AroundPillShape),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size(PROOF_ICON_SIZE),
            tint = AroundTheme.colors.accentText,
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
        Text(
            stringResource(text),
            Modifier.testTag(C.Tag.QUEST_DETAIL_PROOF),
            color = colors.onSurface,
            style = AroundTextStyles.Subtitle,
        )
        Text(
            stringResource(R.string.quest_detail_proof_checked),
            color = colors.onSurfaceVariant,
            style = AroundTextStyles.RowDescription,
        )
      }
    }
  }
}

/** How close to the quest's location, or else the venue's, the proof must be sent, on a map. */
@Composable
private fun RadiusCard(state: VenuePageUiState, quest: VenuePageQuest) {
  Card(
      R.drawable.ic_address_pin,
      R.string.quest_detail_radius,
      trailing = stringResource(R.string.quest_detail_radius_meters, quest.radiusMeters),
      trailingTag = C.Tag.QUEST_DETAIL_RADIUS,
  ) {
    (quest.location ?: state.venueLocation)?.let { location ->
      // Read out by TalkBack: a quest placed somewhere else isn't around the venue (#1070)
      val description =
          if (quest.location != null)
              stringResource(R.string.quest_detail_radius_map_elsewhere, quest.radiusMeters)
          else stringResource(R.string.quest_detail_radius_map, quest.radiusMeters, state.venueName)
      RadiusMap(
          location,
          quest.radiusMeters,
          description,
          Modifier.testTag(C.Tag.QUEST_DETAIL_RADIUS_MAP),
      )
    }
    Text(
        stringResource(R.string.quest_detail_radius_note, state.venueName),
        Modifier.testTag(C.Tag.QUEST_DETAIL_RADIUS_NOTE),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.RowDescription,
    )
  }
}

/**
 * A rounded card of the screen: [icon] and [label] in small capitals, [trailing] on the end when
 * there is one, tagged [trailingTag], and [content] below.
 */
@Composable
private fun Card(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    container: Color = AroundTheme.colors.panel,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: String? = null,
    trailingTag: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
  Column(
      Modifier.fillMaxWidth()
          .clip(AroundShapes.large)
          .background(container)
          .padding(AroundSpacing.Large),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.SegmentGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
          painterResource(icon),
          contentDescription = null,
          Modifier.size(CARD_ICON_SIZE),
          tint = AroundTheme.colors.accentText,
      )
      Text(
          stringResource(label).uppercase(currentLocale()),
          Modifier.weight(1f).semantics { heading() },
          color = labelColor,
          style = AroundTextStyles.Label,
      )
      trailing?.let {
        Text(
            it,
            Modifier.testTag(trailingTag),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = AroundTextStyles.Small,
        )
      }
    }
    content()
  }
}

/** The body of a card, [text], tagged [tag]. */
@Composable
private fun CardText(text: String, tag: String) {
  Text(
      text,
      Modifier.testTag(tag),
      color = MaterialTheme.colorScheme.onSurface,
      style = AroundTextStyles.Description,
  )
}

/** A muted small line of [text] after [icon], tagged [tag]. */
@Composable
private fun IconLine(@DrawableRes icon: Int, text: String, tag: String) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.ExtraSmall),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(CARD_ICON_SIZE), muted)
    Text(text, Modifier.testTag(tag), color = muted, style = AroundTextStyles.Caption)
  }
}

/**
 * The whole of [reward], beyond what its one-line chip can fit, or null when there is nothing more:
 * what a discount or free item applies to, or the full description of an other reward.
 */
internal fun rewardDetails(reward: Reward?): String? =
    when (reward) {
      is Reward.Discount -> reward.specifics
      is Reward.FreeItem -> reward.specifics
      is Reward.Other -> reward.description
      null -> null
    }?.takeIf { it.isNotBlank() }

/** A date such as "Dec 31, 2026", in the order of the phone's locale. */
private const val EXPIRY_SKELETON = "yMMMd"

private val AVATAR_SIZE = 44.dp
private val CARD_ICON_SIZE = 14.dp
private val TEXT_GAP = 2.dp
private val SEAT_SIZE = 36.dp
private val SEAT_ICON_SIZE = 16.dp
private val SEAT_RING = 1.5.dp
private val SEAT_DASH = 4.dp
private val PROOF_TILE_SIZE = 40.dp
private val PROOF_ICON_SIZE = 20.dp
private val PROOF_STATUS_BORDER = 1.5.dp
private val PROOF_STATUS_TILE_SIZE = 44.dp
private val PROOF_STATUS_ICON_SIZE = 22.dp
private val PROOF_STATUS_DOT_SIZE = 6.dp
private val PARTY_CODE_CORNER = 16.dp
private val PARTY_CODE_BORDER = 1.dp
private val PARTY_CODE_COPY_ICON_SIZE = 20.dp
private val PARTY_CODE_SHARE_ICON_SIZE = 18.dp
private const val SAMPLE_QUEST_ID = "quest"
private const val SAMPLE_RESERVATION_ID = "reservation"
private const val SAMPLE_PHOTO_WIDTH = 400
private const val SAMPLE_PHOTO_HEIGHT = 300

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun QuestDetailsPreview() {
  QuestDetailsSample()
}

@Preview(name = "Rejected, light")
@Preview(name = "Rejected, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun QuestDetailsRejectedPreview() {
  QuestDetailsSample(
      reservationIds = mapOf(SAMPLE_QUEST_ID to SAMPLE_RESERVATION_ID),
      completions =
          mapOf(
              SAMPLE_RESERVATION_ID to
                  Completion(
                      id = "completion",
                      reservationId = SAMPLE_RESERVATION_ID,
                      venueId = "venue",
                      explorerUid = "explorer",
                      proof = Proof.Photo("gs://proofs/fox.jpg"),
                      status = CompletionStatus.REJECTED,
                      rejectReason =
                          "The photo is too dark to see the drink. Try again near the window.",
                      submittedAt = 0L,
                  )
          ),
  )
}

@Preview(name = "Party code, light")
@Preview(name = "Party code, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun QuestDetailsPartyCodePreview() {
  QuestDetailsSample(
      reservationIds = mapOf(SAMPLE_QUEST_ID to SAMPLE_RESERVATION_ID),
      acceptedParties = mapOf(SAMPLE_QUEST_ID to 2),
      partyCodes = mapOf(SAMPLE_RESERVATION_ID to "7KQM42"),
  )
}

@Preview(name = "Proof sent by a member, light")
@Preview(name = "Proof sent by a member, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun QuestDetailsSentByMemberPreview() {
  QuestDetailsSample(
      reservationIds = mapOf(SAMPLE_QUEST_ID to SAMPLE_RESERVATION_ID),
      completions =
          mapOf(
              SAMPLE_RESERVATION_ID to
                  Completion(
                      id = "completion",
                      reservationId = SAMPLE_RESERVATION_ID,
                      venueId = "venue",
                      explorerUid = "lea",
                      proof = Proof.Photo("gs://proofs/fox.jpg"),
                      status = CompletionStatus.PENDING,
                      rejectReason = null,
                      submittedAt = 0L,
                  )
          ),
      acceptedParties = mapOf(SAMPLE_QUEST_ID to 3),
      proofSenders = mapOf(SAMPLE_RESERVATION_ID to ProofSender("Lea")),
      // A blank photo, so the preview shows where the party's photo sits (#555)
      proofPhotos =
          mapOf("gs://proofs/fox.jpg" to ImageBitmap(SAMPLE_PHOTO_WIDTH, SAMPLE_PHOTO_HEIGHT)),
  )
}

@Composable
private fun QuestDetailsSample(
    reservationIds: Map<String, String> = emptyMap(),
    completions: Map<String, Completion> = emptyMap(),
    acceptedParties: Map<String, Int> = emptyMap(),
    partyCodes: Map<String, String> = emptyMap(),
    proofSenders: Map<String, ProofSender> = emptyMap(),
    proofPhotos: Map<String, ImageBitmap> = emptyMap(),
) {
  val quest =
      VenuePageQuest(
          questId = SAMPLE_QUEST_ID,
          title = "Find the hidden fox",
          description =
              "Spot the little ceramic fox hidden somewhere in the café and snap a photo.",
          requirements = "Show the photo at the counter before you leave.",
          proofType = ProofType.PHOTO,
          minPartySize = 4,
          reward = Reward.FreeItem("croissant", specifics = "Plain or almond"),
      )
  AroundAppTheme {
    QuestDetailsScreen(
        VenuePageUiState(
            status = VenuePageStatus.LOADED,
            venueName = "Café Lumière",
            avatar = VenueAvatar.Initials("CL"),
            address = "Rue de Bourg 12, Lausanne",
            quests = listOf(quest),
            selectedQuestId = quest.questId,
            detailQuestId = quest.questId,
            reservationIds = reservationIds,
            completions = completions,
            acceptedParties = acceptedParties,
            partyCodes = partyCodes,
            proofSenders = proofSenders,
            proofPhotos = proofPhotos,
        ),
        quest,
        onBack = {},
        onAccept = {},
        onCancel = {},
    )
  }
}
