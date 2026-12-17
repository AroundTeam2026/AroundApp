// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.dashboard

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.approvedChatClosesAt
import com.github.aroundteam2026.aroundapp.model.chat.isChatOpenAt
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.createdParty
import com.github.aroundteam2026.aroundapp.model.party.creatorFirst
import com.github.aroundteam2026.aroundapp.model.party.hasExactPartySize
import com.github.aroundteam2026.aroundapp.model.party.meetsPartySize
import com.github.aroundteam2026.aroundapp.model.party.observeJoinedMembers
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.isActive
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.observeProfiles
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.chat.untilClosed
import com.github.aroundteam2026.aroundapp.ui.map.INITIALS_AVATAR
import com.github.aroundteam2026.aroundapp.ui.map.venuePicture
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Holds the dashboard of the signed-in venue: its name, the proofs to review and those it rejected,
 * its pending and approved reservations with their quest titles and parties, and how many of its
 * quests are active.
 *
 * Each party lists its joined members with their profiles' names and pictures, and each proof shows
 * the picture of its reservation's creator, whom it names. A picture is downloaded once, the first
 * time a member has it, and decoded with [decode]; until then, or if that fails, the member shows
 * initials. A failed download is tried again on the next change to the members' profiles, or on
 * [retry]. The header's picture of the venue works the same way, tried again when the venue
 * changes.
 *
 * It keeps up with changes while the dashboard is watched; if listening fails, it shows
 * [VenueDashboardStatus.FAILED] until [retry]. [approve] and [decline] answer a pending reservation
 * through an [AnswerSaver]; a failure sets [VenueDashboardUiState.updateFailed] until
 * [clearUpdateError]. A pending reservation whose party doesn't have its quest's size has an
 * [ApproveBlock], and [approve] ignores it. Proofs are reviewed on their own screen.
 *
 * Approving and declining are Firestore transactions, which fail offline: while
 * [connectivityRepository] says the device is offline, [VenueDashboardUiState.offline] is set and
 * [approve] and [decline] do nothing.
 *
 * An approved reservation whose chat is open at the time by [clock], in epoch milliseconds, has
 * [DashboardReservation.chatOpen], so its row offers "Message the party". The time is read again
 * every minute while a chat is open, and exactly when the next one closes, so its button goes then.
 */
class VenueDashboardViewModel(
    authRepository: AuthRepository,
    private val reservationRepository: ReservationRepository,
    private val questRepository: QuestRepository,
    private val venueRepository: VenueRepository,
    private val partyRepository: PartyRepository,
    private val completionRepository: CompletionRepository,
    private val userRepository: UserRepository,
    private val pictureRepository: UserPictureRepository,
    connectivityRepository: ConnectivityRepository,
    clock: () -> Long = System::currentTimeMillis,
    private val decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  /** Bumped by [retry]: each new value restarts the listeners, even for the same venue. */
  private val retries = MutableStateFlow(0)

  /** Saves the answers to reservations. */
  private val answers = AnswerSaver(viewModelScope, TAG)

  /**
   * The members' and the venue's pictures, each downloaded once and tried again after a failure.
   */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decode)

  /** What the dashboard shows now; the screen observes it. */
  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<VenueDashboardUiState> =
      combine(
              combine(authRepository.currentUserId, retries) { venueId, _ -> venueId }
                  .flatMapLatest { venueId ->
                    if (venueId == null) flowOf(VenueDashboardUiState()) else listen(venueId)
                  }
                  .untilClosed(clock) { listened -> listened.nextChatClosingAfter(clock()) },
              answers.state,
              connectivityRepository.isOnline.distinctUntilChanged(),
          ) { (listened, time), answers, online ->
            val pending = listened.needsAnswer.mapTo(HashSet()) { it.reservationId }
            listened
                .withChatsOpenAt(time)
                .copy(
                    savingIds = answers.savingAmong(pending),
                    updateFailed = answers.failed,
                    offline = !online,
                )
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              VenueDashboardUiState(),
          )

  /**
   * Approves the pending reservation [reservationId]; see [answer]. Does nothing while the
   * dashboard shows it with an [ApproveBlock], since the rules would refuse it.
   */
  fun approve(reservationId: String) {
    val shown = uiState.value.needsAnswer.find { it.reservationId == reservationId }
    if (shown?.approveBlock != null) return
    answer(reservationId, ReservationStatus.APPROVED)
  }

  /** Declines the pending reservation [reservationId]; see [answer]. */
  fun decline(reservationId: String) = answer(reservationId, ReservationStatus.REJECTED)

  /** Clears [VenueDashboardUiState.updateFailed], once the screen has shown it. */
  fun clearUpdateError() = answers.clearFailure()

  /** Listens again, after listening failed. */
  fun retry() {
    retries.update { it + 1 }
  }

  /**
   * Moves the reservation [reservationId] to [status], saved by [answers]: a double tap saves once,
   * it stays saving until the listener shows it is no longer pending, and a failure sets
   * [VenueDashboardUiState.updateFailed]. Does nothing offline, where the transaction would fail.
   */
  private fun answer(reservationId: String, status: ReservationStatus) {
    if (uiState.value.offline) return
    answers.answer(reservationId, "reservation $reservationId with $status") {
      reservationRepository.updateStatus(reservationId, status)
    }
  }

  /**
   * The dashboard of the venue [venueId], from the venue, its reservations, their parties and the
   * members' profiles, its proofs and its quests. A failing listener gives a failed dashboard, but
   * a profile that can't be read only leaves its member unnamed.
   *
   * The parties are read again only when the reservations to read change, not on every new or
   * rejected proof or every answer that keeps them, and the profiles only when the members change.
   * An approved proof ends its visit, so it drops that party and the others are read again.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun listen(venueId: String): Flow<VenueDashboardUiState> = channelFlow {
    // One listener each, shared by the dashboard and the parties to read
    val lists =
        combine(
                reservationRepository.observeForVenue(venueId),
                completionRepository.observeForVenue(venueId),
                ::Pair,
            )
            .shareIn(this, SharingStarted.Eagerly, replay = 1)
    val parties =
        partyRepository
            .observeJoinedMembers(
                lists.map { (reservations, completions) -> partyIdsOf(reservations, completions) }
            )
            .shareIn(this, SharingStarted.Eagerly, replay = 1)
    val listsWithParties =
        combine(lists, parties) { (reservations, completions), joined ->
              // Right after the ids change the parties are still the old ones: wait for
              // the new ones rather than show an empty party
              if (joined.keys.containsAll(partyIdsOf(reservations, completions))) {
                Triple(reservations, completions, joined)
              } else {
                null
              }
            }
            .filterNotNull()
    val profiles =
        parties
            .map { joined -> joined.values.flatten().mapTo(HashSet()) { it.uid } }
            .distinctUntilChanged()
            .flatMapLatest { userRepository.observeProfiles(it) }
            .onEach { profiles -> pictures.load(profiles.values.mapNotNull { it?.pictureUrl }) }
    combine(
            listsWithParties,
            questRepository.observeQuestsByVenue(venueId),
            venueRepository.observeVenue(venueId).onEach { venue ->
              pictures.load(listOfNotNull(venue?.pictureUrl))
            },
            profiles,
            pictures.pictures,
        ) { (reservations, completions, joined), quests, venue, profiles, pictures ->
          dashboardOf(
              reservations,
              joined,
              quests,
              venue,
              completions,
              profiles = profiles,
              pictures = pictures,
          )
        }
        .collect { send(it) }
  }
      // The repositories' flows throw if the backend stops a listener
      .catch {
        Log.w(TAG, "Listening to the dashboard of $venueId failed", it)
        emit(VenueDashboardUiState(status = VenueDashboardStatus.FAILED))
      }

  companion object {
    private const val TAG = "VenueDashboardViewModel"

    /** How long the listeners outlive the tab, so a quick rotation doesn't restart them. */
    private const val STOP_TIMEOUT_MS = 5_000L

    /** Builds the [VenueDashboardViewModel] of the signed-in venue with the app's repositories. */
    fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        VenueDashboardViewModel(
            container.auth,
            container.reservations,
            container.quests,
            container.venues,
            container.parties,
            container.completions,
            container.users,
            container.userPictures,
            container.connectivity,
        )
      }
    }
  }
}

/**
 * The ids of the reservations whose visit is over: the venue approved their proof. Their
 * reservation stays [ReservationStatus.APPROVED], so only the proof tells them apart.
 */
private fun finishedIdsOf(completions: List<Completion>) =
    completions
        .filter { it.status == CompletionStatus.APPROVED }
        .mapTo(HashSet()) { it.reservationId }

/**
 * The reservations whose parties the dashboard shows: the pending and approved ones whose visit
 * isn't over ([finishedIdsOf]), and those of the pending and rejected proofs, whose reservation may
 * have been cancelled since.
 */
private fun partyIdsOf(
    reservations: List<Reservation>,
    completions: List<Completion>,
): Set<String> {
  val finished = finishedIdsOf(completions)
  return reservations
      .filter { it.status.isActive && it.id !in finished }
      .mapTo(HashSet()) { it.id } +
      completions.filter { it.status != CompletionStatus.APPROVED }.map { it.reservationId }
}

/**
 * The loaded dashboard of [venue], built from [reservations], the joined members of their [parties]
 * keyed by reservation id, [quests], the venue's [completions], and the members' [profiles] and
 * downloaded [pictures], keyed by uid and by location.
 *
 * Pending reservations need an answer, oldest request first, and approved ones are upcoming, most
 * recently approved first, so the one just approved is on top; one approved by v0.1.5 or older has
 * no [Reservation.approvedAt] and goes by its request. Ties go to the smallest id; rejected and
 * cancelled ones are left out, and so are those whose visit is over, their proof approved
 * ([finishedIdsOf]). The proofs to review are listed oldest first, and the rejected proofs the
 * opposite way, most recently sent first. A missing party counts as empty, and an unreadable
 * [venue] leaves the header empty. Each pending reservation gets its [ApproveBlock] from its quest
 * and party, and each approved one whose party is now below its quest's size gets that size,
 * [shortOfSizeOf]. Reservations have no visit time yet, so nothing is sorted or filtered by slot.
 */
internal fun dashboardOf(
    reservations: List<Reservation>,
    parties: Map<String, List<PartyMember>>,
    quests: List<Quest>,
    venue: Venue?,
    completions: List<Completion>,
    profiles: Map<String, User?> = emptyMap(),
    pictures: Map<String, ImageBitmap> = emptyMap(),
): VenueDashboardUiState {
  val questsById = quests.associateBy { it.id }
  val reservationsById = reservations.associateBy { it.id }
  val finished = finishedIdsOf(completions)
  fun proofs(status: CompletionStatus) =
      completions
          .filter { it.status == status }
          .sortedWith(compareBy<Completion> { it.submittedAt }.thenBy { it.id })
          .map {
            val reservation = reservationsById[it.reservationId]
            val party = parties[it.reservationId].orEmpty()
            // The row names the reservation's creator, so it shows their picture too
            val creator = reservation?.let { r -> party.firstOrNull { m -> m.createdParty(r) } }
            it.toDashboardProof(reservation, questsById, party.size)
                .copy(picture = profiles[creator?.uid]?.pictureUrl?.let(pictures::get))
          }
  fun withStatus(status: ReservationStatus, order: Comparator<Reservation>) =
      reservations
          .filter { it.status == status && it.id !in finished }
          .sortedWith(order.thenBy { it.id })
          .map {
            val members =
                parties[it.id].orEmpty().creatorFirst(it).map { member ->
                  val profile = profiles[member.uid]
                  DashboardMember(profile?.displayName, profile?.pictureUrl?.let(pictures::get))
                }
            it.toDashboardReservation(questsById, members)
          }
  return VenueDashboardUiState(
      status = VenueDashboardStatus.LOADED,
      venueName = venue?.name.orEmpty(),
      avatar = venue?.let { venuePicture(it, pictures) ?: INITIALS_AVATAR(it, it.name) },
      needsAnswer = withStatus(ReservationStatus.PENDING, compareBy { it.createdAt }),
      upcoming =
          withStatus(
              ReservationStatus.APPROVED,
              compareByDescending { it.approvedAt ?: it.createdAt },
          ),
      activeQuestsCount = quests.count { it.status == QuestStatus.ACTIVE },
      proofsToReview = proofs(CompletionStatus.PENDING),
      rejectedProofs = proofs(CompletionStatus.REJECTED).asReversed(),
  )
}

/**
 * This dashboard with each upcoming reservation's [DashboardReservation.chatOpen] set for [now], in
 * epoch milliseconds: open until its [DashboardReservation.chatClosesAt], by [isChatOpenAt].
 */
internal fun VenueDashboardUiState.withChatsOpenAt(now: Long): VenueDashboardUiState =
    copy(upcoming = upcoming.map { it.copy(chatOpen = isChatOpenAt(it.chatClosesAt, now)) })

/**
 * When the first chat of the upcoming reservations still open at [now] closes, in epoch
 * milliseconds, or null if none is open.
 */
internal fun VenueDashboardUiState.nextChatClosingAfter(now: Long): Long? =
    upcoming.mapNotNull { it.chatClosesAt }.filter { now < it }.minOrNull()

/**
 * Why a pending party of [joined] explorers can't be approved for [quest], or null if it has the
 * size [quest] asks for, as [meetsPartySize] tells. A null [quest] was deleted.
 */
internal fun approveBlockOf(quest: Quest?, joined: Int): ApproveBlock? =
    when {
      quest == null -> ApproveBlock.QuestMissing
      quest.meetsPartySize(joined) -> null
      joined < quest.minPartySize -> ApproveBlock.TooFew(quest.minPartySize - joined)
      else -> ApproveBlock.TooMany(joined, quest.minPartySize)
    }

/**
 * The size [quest] asks for if an approved party of [joined] explorers is below it, or null.
 * Explorers only join a pending party, so an approved one only shrinks, as its members leave, but
 * the venue can still raise the size, which locks only while a reservation is pending. Not
 * [meetsPartySize]: a party above a size the venue made exact after approving it isn't short. A
 * party not read, so of no member, or of a deleted [quest] gets null rather than "expect 0".
 */
internal fun shortOfSizeOf(quest: Quest?, joined: Int): Int? =
    quest?.minPartySize?.takeIf { joined in 1 until it }

/**
 * The row of this reservation, whose party has [members], leader first: the leader's name is their
 * profile's, or else the one stored with the reservation. Only a pending reservation gets an
 * [ApproveBlock]: an approved one has nothing to approve. Only an approved one gets a
 * [DashboardReservation.shortOfSize]: a pending one's [ApproveBlock] already says it is too small.
 */
private fun Reservation.toDashboardReservation(
    questsById: Map<String, Quest>,
    members: List<DashboardMember>,
): DashboardReservation {
  val quest = questsById[questId]
  return DashboardReservation(
      reservationId = id,
      questTitle = quest?.title,
      explorerName = members.firstOrNull()?.name ?: explorerName.ifBlank { null },
      partySize = members.size,
      requestedAt = createdAt,
      approved = status == ReservationStatus.APPROVED,
      approveBlock =
          approveBlockOf(quest, members.size).takeIf { status == ReservationStatus.PENDING },
      members = members,
      groupSize = quest?.minPartySize?.takeIf { it > 1 },
      exactGroupSize = quest?.hasExactPartySize == true,
      shortOfSize =
          shortOfSizeOf(quest, members.size).takeIf { status == ReservationStatus.APPROVED },
      chatClosesAt = approvedChatClosesAt,
  )
}

private fun Completion.toDashboardProof(
    reservation: Reservation?,
    questsById: Map<String, Quest>,
    partySize: Int,
) =
    DashboardProof(
        completionId = id,
        explorerName = reservation?.explorerName?.ifBlank { null },
        questTitle = reservation?.let { questsById[it.questId]?.title },
        partySize = partySize,
        proofType = proof.type,
        sentAt = submittedAt,
        rejectReason = rejectReason,
    )
