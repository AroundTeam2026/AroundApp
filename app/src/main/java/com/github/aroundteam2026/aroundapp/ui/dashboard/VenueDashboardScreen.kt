// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.dashboard

import android.content.res.Configuration
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.OfflineHint
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.quest.QuestAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.currentLocale
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.venuepage.venueAvatarStyle
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/**
 * The venue's Dashboard tab, as the Figma frame `Venue dashboard`: a header with the venue and
 * today's date, the pending and active quests counts, then the proofs to review, the reservations
 * that need an answer, the approved ones and the proofs the venue rejected, as `M2 · Dashboard ·
 * rejected proofs`. The header's chat button calls [onOpenMessages], which opens the venue's open
 * chats with explorers, and its avatar [onOpenProfile], which opens the venue's profile. Approve
 * and Decline answer a pending reservation: its buttons are disabled while the answer is saved, and
 * a failed answer shows a snackbar once. Offline, both buttons are disabled. Tapping a proof, to
 * review or rejected, calls [onOpenProof] with its completion's id, and "Message the party" on an
 * approved reservation calls [onOpenChat] with its id. With [showOfflineBanner], by default while
 * the shell says the device is offline, the offline banner sits under the header and stays at the
 * top while the list scrolls. While reservations wait for an answer offline, that slot says instead
 * that Approve and Decline need a connection, so the venue sees one offline card, not two.
 *
 * Figma's "Today" count is left out: reservations have no visit time yet (see
 * [VenueDashboardUiState]).
 */
@Composable
fun VenueDashboardScreen(
    viewModel: VenueDashboardViewModel,
    modifier: Modifier = Modifier,
    onOpenProof: (String) -> Unit = {},
    onOpenMessages: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenChat: (String) -> Unit = {},
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val updateFailed = stringResource(R.string.dashboard_update_failed)
  LaunchedEffect(state.updateFailed) {
    if (state.updateFailed) {
      // Launched in the screen's scope, not in this effect: clearing the error changes the
      // effect's key, which would cancel a snackbar shown from inside it
      scope.launch { snackbarHostState.showSnackbar(updateFailed) }
      // Cleared at once, so the snackbar doesn't show again when the screen is recreated
      viewModel.clearUpdateError()
    }
  }
  VenueDashboardContent(
      state,
      onApprove = viewModel::approve,
      onDecline = viewModel::decline,
      onRetry = viewModel::retry,
      modifier = modifier,
      onOpenProof = onOpenProof,
      onOpenMessages = onOpenMessages,
      onOpenProfile = onOpenProfile,
      onOpenChat = onOpenChat,
      showOfflineBanner = showOfflineBanner,
      snackbarHostState = snackbarHostState,
  )
}

/**
 * Stateless dashboard showing [state]. [onApprove] and [onDecline] take a reservation's id;
 * [onRetry] listens again after a failure; [onOpenProof] takes a proof's completion id;
 * [onOpenMessages] opens the venue's open chats from the header's chat button, [onOpenProfile] its
 * profile from the header's avatar, and [onOpenChat] the chat of an approved reservation's id, from
 * its "Message the party". [snackbarHostState] shows a failed answer. [clock] dates the header and
 * the rows.
 */
@Composable
internal fun VenueDashboardContent(
    state: VenueDashboardUiState,
    onApprove: (String) -> Unit,
    onDecline: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProof: (String) -> Unit = {},
    onOpenMessages: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenChat: (String) -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    clock: Clock = Clock.systemDefaultZone(),
    showOfflineBanner: Boolean = false,
) {
  Box(
      modifier
          .fillMaxSize()
          .background(AroundTheme.colors.panel)
          .padding(
              if (state.status == VenueDashboardStatus.FAILED) AroundSpacing.ScreenHorizontal
              else 0.dp
          ),
      contentAlignment = Alignment.Center,
  ) {
    when (state.status) {
      VenueDashboardStatus.LOADING ->
          CircularProgressIndicator(Modifier.testTag(C.Tag.DASHBOARD_LOADING))
      VenueDashboardStatus.FAILED -> LoadFailed(onRetry)
      VenueDashboardStatus.LOADED ->
          Dashboard(
              state,
              onApprove,
              onDecline,
              onOpenProof,
              onOpenMessages,
              onOpenProfile,
              onOpenChat,
              clock,
              showOfflineBanner,
          )
    }
    if (showOfflineBanner && state.status != VenueDashboardStatus.LOADED) {
      OfflineBanner(Modifier.align(Alignment.TopCenter).padding(AroundSpacing.ScreenHorizontal))
    }
    SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
  }
}

/** The loaded dashboard as one scrolling list, so the sections scroll with the header. */
@Composable
private fun Dashboard(
    state: VenueDashboardUiState,
    onApprove: (String) -> Unit,
    onDecline: (String) -> Unit,
    onOpenProof: (String) -> Unit,
    onOpenMessages: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenChat: (String) -> Unit,
    clock: Clock,
    showOfflineBanner: Boolean,
) {
  // Many pending requests would push "Upcoming" far down, so only the first few show at first
  var showAllPending by rememberSaveable { mutableStateOf(false) }
  val pending =
      if (showAllPending) state.needsAnswer else state.needsAnswer.take(PENDING_SHOWN_FIRST)
  // Rejected proofs stay until their party sends a new one, so they could pile up the same way
  var showAllRejected by rememberSaveable { mutableStateOf(false) }
  val rejected =
      if (showAllRejected) state.rejectedProofs else state.rejectedProofs.take(REJECTED_SHOWN_FIRST)
  LazyColumn(
      Modifier.fillMaxSize().testTag(C.Tag.DASHBOARD_LIST),
      contentPadding = PaddingValues(AroundSpacing.ScreenHorizontal),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
  ) {
    item { Header(state.venueName, state.avatar, clock, onOpenMessages, onOpenProfile) }
    if (showOfflineBanner || state.showsOfflineHint) {
      // Sticky, so the venue still sees why Approve and Decline are off after scrolling down
      stickyHeader {
        // Opaque, so rows scrolling under it don't show around the card, and in the Dashboard's
        // own colour, so it doesn't draw a band of another colour around the card (#1000)
        Box(
            Modifier.fillMaxWidth()
                .background(AroundTheme.colors.panel)
                .testTag(C.Tag.DASHBOARD_OFFLINE_SLOT)
        ) {
          // One card: the answer hint replaces the app-wide banner rather than stacking under it
          if (state.showsOfflineHint) OfflineHint(R.string.offline_answer_needs_connection)
          else OfflineBanner()
        }
      }
    }
    item { Summary(state, Modifier.padding(top = AroundSpacing.ExtraSmall)) }
    if (state.isEmpty) {
      item { NoReservations() }
    } else {
      section(
          R.string.dashboard_proofs_to_review,
          state.proofsToReview.size,
          C.Tag.DASHBOARD_PROOFS,
      )
      items(state.proofsToReview, key = { PROOF_KEY_PREFIX + it.completionId }) {
        DashboardProofRow(it, onOpen = { onOpenProof(it.completionId) }, clock = clock)
      }
      section(R.string.dashboard_needs_answer, state.needsAnswer.size, C.Tag.DASHBOARD_NEEDS_ANSWER)
      reservations(pending, state.savingIds, state.offline, onApprove, onDecline, onOpenChat, clock)
      showAll(pending.size, state.needsAnswer.size, C.Tag.DASHBOARD_SHOW_ALL) {
        showAllPending = true
      }
      section(R.string.dashboard_upcoming, state.upcoming.size, C.Tag.DASHBOARD_UPCOMING)
      reservations(
          state.upcoming,
          state.savingIds,
          state.offline,
          onApprove,
          onDecline,
          onOpenChat,
          clock,
      )
      // Nothing left to do there, so its count is grey rather than purple
      section(
          R.string.dashboard_rejected_proofs,
          state.rejectedProofs.size,
          C.Tag.DASHBOARD_REJECTED_PROOFS,
          muted = true,
      )
      items(rejected, key = { REJECTED_KEY_PREFIX + it.completionId }) {
        DashboardProofRow(it, onOpen = { onOpenProof(it.completionId) }, clock = clock)
      }
      showAll(rejected.size, state.rejectedProofs.size, C.Tag.DASHBOARD_SHOW_ALL_REJECTED) {
        showAllRejected = true
      }
    }
  }
}

/**
 * "Dashboard", the venue's name and today's date, a chat button that calls [onOpenMessages], and
 * the venue's avatar, a button that calls [onOpenProfile].
 */
@Composable
private fun Header(
    venueName: String,
    avatar: VenueAvatar?,
    clock: Clock,
    onOpenMessages: () -> Unit,
    onOpenProfile: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val locale = currentLocale()
  val today =
      DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, DAY_SKELETON), locale)
          .format(LocalDate.now(clock))
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
      Text(
          stringResource(R.string.dashboard_title),
          color = colors.onBackground,
          style = AroundTextStyles.PageTitle,
      )
      Text(
          if (venueName.isEmpty()) today
          else stringResource(R.string.dashboard_venue_and_date, venueName, today),
          Modifier.testTag(C.Tag.DASHBOARD_VENUE),
          color = colors.onSurfaceVariant,
          style = AroundTextStyles.Caption,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(
        onOpenMessages,
        Modifier.size(HEADER_AVATAR_SIZE).testTag(C.Tag.DASHBOARD_MESSAGES),
    ) {
      Icon(
          painterResource(R.drawable.ic_chat),
          stringResource(R.string.venue_messages_title),
          tint = colors.onBackground,
      )
    }
    if (avatar != null) {
      val openProfile = stringResource(R.string.dashboard_open_profile)
      QuestAvatar(
          avatar,
          venueAvatarStyle().copy(size = HEADER_AVATAR_SIZE, textStyle = HEADER_AVATAR_STYLE),
          Modifier.testTag(C.Tag.DASHBOARD_PROFILE)
              .clip(AroundPillShape)
              .clickable(role = Role.Button, onClick = onOpenProfile)
              // Read out as what it opens, rather than as the venue's initials
              .clearAndSetSemantics { contentDescription = openProfile },
      )
    }
  }
}

/** The counts, side by side; the pending one in the accent colour. */
@Composable
private fun Summary(state: VenueDashboardUiState, modifier: Modifier) {
  val ink = MaterialTheme.colorScheme.onSurface
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(AroundSpacing.CompactGap)) {
    Stat(
        state.pendingCount,
        R.string.dashboard_stat_pending,
        AroundTheme.colors.accentText,
        C.Tag.DASHBOARD_STAT_PENDING,
    )
    Stat(
        state.activeQuestsCount,
        R.string.dashboard_stat_active_quests,
        ink,
        C.Tag.DASHBOARD_STAT_ACTIVE_QUESTS,
    )
  }
}

/** One count, big, above what it counts. [tag] marks the count. */
@Composable
private fun RowScope.Stat(value: Int, @StringRes label: Int, color: Color, tag: String) {
  Column(
      Modifier.weight(1f)
          .background(MaterialTheme.colorScheme.surface, AroundCorners.Card)
          .padding(horizontal = AroundSpacing.InsetPadding, vertical = AroundSpacing.Medium),
      verticalArrangement = Arrangement.spacedBy(TEXT_GAP),
  ) {
    Text(value.toString(), Modifier.testTag(tag), color = color, style = STAT_STYLE)
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Small,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * "Show all [total]" under a section that shows only [shown] of its rows, which calls [onClick];
 * left out once every row shows.
 */
private fun LazyListScope.showAll(shown: Int, total: Int, tag: String, onClick: () -> Unit) {
  if (shown >= total) return
  item(key = tag) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) {
      Text(
          stringResource(R.string.dashboard_show_all, total),
          color = AroundTheme.colors.accentText,
          style = AroundTextStyles.Subtitle,
      )
    }
  }
}

/**
 * A section's heading, [title], with its [count] in a badge, purple unless [muted], a little apart
 * from what is above. Left out when the section is empty.
 */
private fun LazyListScope.section(
    @StringRes title: Int,
    count: Int,
    tag: String,
    muted: Boolean = false,
) {
  if (count == 0) return
  item(key = tag) {
    Row(
        Modifier.padding(top = AroundSpacing.Small).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      val colors = MaterialTheme.colorScheme
      Text(stringResource(title), color = colors.onBackground, style = AroundTextStyles.CardHeading)
      Text(
          count.toString(),
          Modifier.background(
                  if (muted) colors.onSurfaceVariant else colors.primary,
                  AroundPillShape,
              )
              .padding(horizontal = AroundSpacing.Small, vertical = BADGE_VERTICAL),
          color = if (muted) colors.surface else colors.onPrimary,
          style = AroundTextStyles.Badge,
      )
    }
  }
}

/**
 * The rows of [reservations]; those in [savingIds] have their buttons disabled, and all of them
 * while [offline].
 */
private fun LazyListScope.reservations(
    reservations: List<DashboardReservation>,
    savingIds: Set<String>,
    offline: Boolean,
    onApprove: (String) -> Unit,
    onDecline: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    clock: Clock,
) {
  items(reservations, key = DashboardReservation::reservationId) {
    DashboardReservationRow(
        it,
        onDecline = { onDecline(it.reservationId) },
        onApprove = { onApprove(it.reservationId) },
        onMessageParty = { onOpenChat(it.reservationId) },
        saving = it.reservationId in savingIds,
        offline = offline,
        clock = clock,
    )
  }
}

/** No reservation or proof to show yet: why, and where they will come from. */
@Composable
private fun NoReservations() {
  Column(
      Modifier.fillMaxWidth()
          .padding(top = AroundSpacing.HeadingGap)
          .testTag(C.Tag.DASHBOARD_EMPTY),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
  ) {
    Text(
        stringResource(R.string.dashboard_empty_title),
        color = MaterialTheme.colorScheme.onBackground,
        style = AroundTextStyles.SheetTitle,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.dashboard_empty_body),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Description,
        textAlign = TextAlign.Center,
    )
  }
}

/** Why the dashboard couldn't be loaded, and a button to try again. */
@Composable
private fun LoadFailed(onRetry: () -> Unit) {
  Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    Text(
        stringResource(R.string.dashboard_failed),
        Modifier.testTag(C.Tag.DASHBOARD_FAILED),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = AroundTextStyles.Description,
        textAlign = TextAlign.Center,
    )
    Button(onRetry, Modifier.testTag(C.Tag.DASHBOARD_RETRY)) {
      Text(stringResource(R.string.try_again), style = AroundTextStyles.Button)
    }
  }
}

/** How many pending reservations show before "Show all", as the Figma note on long lists asks. */
internal const val PENDING_SHOWN_FIRST = 3

/** How many rejected proofs show before "Show all", as for the pending reservations. */
internal const val REJECTED_SHOWN_FIRST = 3

/** The weekday, day and month, in the order of the device's language. */
private const val DAY_SKELETON = "EEEdMMM"

/**
 * Starts the list key of each proof to review. A proof's completion id is its reservation's id,
 * which also keys the reservation's row, and keys must be unique in the list.
 */
private const val PROOF_KEY_PREFIX = "proof:"

/** Starts the list key of each rejected proof, for the same reason as [PROOF_KEY_PREFIX]. */
private const val REJECTED_KEY_PREFIX = "rejected:"
private val TEXT_GAP = 2.dp
// Figma's counts are 26 sp, between the app's page and sheet titles
private val STAT_STYLE = AroundTextStyles.PageTitle.copy(fontSize = 26.sp)
private val BADGE_VERTICAL = 2.dp
private val HEADER_AVATAR_SIZE = 48.dp
private val HEADER_AVATAR_STYLE = AroundTextStyles.AvatarLarge.copy(fontSize = 17.sp)

// Internal, not private, so a test can draw it: the previews are code too
@Preview(name = "Light", heightDp = 917)
@Preview(name = "Dark", heightDp = 917, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun VenueDashboardPreview() {
  val now = System.currentTimeMillis()
  fun reservation(id: String, title: String, name: String, party: Int, approved: Boolean) =
      DashboardReservation(
          reservationId = id,
          questTitle = title,
          explorerName = name,
          partySize = party,
          requestedAt = now - 12 * DateUtils.MINUTE_IN_MILLIS,
          approved = approved,
      )
  AroundAppTheme {
    VenueDashboardContent(
        VenueDashboardUiState(
            status = VenueDashboardStatus.LOADED,
            venueName = "Café Lumière",
            avatar = VenueAvatar.Initials("CL"),
            needsAnswer =
                listOf(
                    reservation("a", "Find the hidden fox", "Yusuf S.", 3, approved = false),
                    reservation("b", "Brunch for six", "Nora B.", 6, approved = false),
                ),
            upcoming =
                listOf(reservation("c", "Find the hidden fox", "Camille D.", 1, approved = true)),
            activeQuestsCount = 2,
            proofsToReview =
                listOf(
                    DashboardProof(
                        completionId = "p",
                        explorerName = "Yusuf S.",
                        questTitle = "Find the hidden fox",
                        partySize = 4,
                        proofType = ProofType.PHOTO,
                        sentAt = now - 2 * DateUtils.MINUTE_IN_MILLIS,
                    )
                ),
        ),
        onApprove = {},
        onDecline = {},
        onRetry = {},
    )
  }
}

// Internal, not private, so a test can draw it
@Preview(name = "Offline, light")
@Preview(name = "Offline, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun VenueDashboardOfflinePreview() {
  AroundAppTheme {
    VenueDashboardContent(
        VenueDashboardUiState(
            status = VenueDashboardStatus.LOADED,
            venueName = "Café Lumière",
            avatar = VenueAvatar.Initials("CL"),
            needsAnswer =
                listOf(
                    DashboardReservation(
                        reservationId = "a",
                        questTitle = "Find the hidden fox",
                        explorerName = "Yusuf S.",
                        partySize = 3,
                        requestedAt = System.currentTimeMillis(),
                        approved = false,
                    )
                ),
            offline = true,
        ),
        onApprove = {},
        onDecline = {},
        onRetry = {},
    )
  }
}

@Preview(name = "Empty, light")
@Preview(name = "Empty, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VenueDashboardEmptyPreview() {
  AroundAppTheme {
    VenueDashboardContent(
        VenueDashboardUiState(status = VenueDashboardStatus.LOADED, venueName = "Café Lumière"),
        onApprove = {},
        onDecline = {},
        onRetry = {},
    )
  }
}
