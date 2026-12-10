// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.party.leavesPartiesOf
import com.github.aroundteam2026.aroundapp.model.party.observeParties
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueueProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationCanceller
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.model.reservation.isActive
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.map.INITIALS_AVATAR
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.observeOnlineNow
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSenders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the overview of the quests the explorer [explorerUid] accepted, for the Quests tab.
 *
 * It listens to the explorer's reservations and keeps the pending and approved ones, each with its
 * quest, read once, and its venue and party, which it listens to, as well as their completions,
 * which say where the party's proof stands, whichever member sent it, and the profile of a member
 * other than the explorer who sent one, to name them. A photo proof queued in [proofUploadQueue]
 * shows as waiting to upload until it leaves the queue, and as not sent if it failed for good. Rows
 * follow the reservations, the venues, the parties, the completions, the queue and those profiles
 * as they change. If anything fails, including the reservations' listener after sign-out, the
 * overview shows [OverviewStatus.FAILED] until [retry]. The explorer can [cancel] a reservation, or
 * leave the party of one they joined rather than created, but not while [OverviewUiState.offline]
 * says the device is offline, which it follows from [connectivityRepository].
 */
class OverviewViewModel(
    private val explorerUid: String,
    private val reservationRepository: ReservationRepository,
    private val questRepository: QuestRepository,
    private val venueRepository: VenueRepository,
    private val partyRepository: PartyRepository,
    private val completionRepository: CompletionRepository,
    private val userRepository: UserRepository,
    private val connectivityRepository: ConnectivityRepository,
    private val proofUploadQueue: ProofUploadQueue,
) : ViewModel() {
  private val mutableUiState = MutableStateFlow(OverviewUiState())
  /** What the overview shows now; the screen observes it. */
  val uiState: StateFlow<OverviewUiState> = mutableUiState.asStateFlow()

  private var listening: Job? = null

  /** Who sent the proofs; the rows don't wait for their profiles to name them. */
  private val proofSenders = ProofSenders(userRepository, explorerUid)

  private val canceller =
      ReservationCanceller(reservationRepository, partyRepository, proofUploadQueue)

  init {
    watchConnectivity()
    listen()
  }

  /** Whether the device is online now: the overview says it isn't a moment later. */
  private val online = connectivityRepository.observeOnlineNow(viewModelScope, TAG)

  private fun watchConnectivity() {
    viewModelScope.launch {
      connectivityRepository.observeOffline(TAG).collect { offline ->
        mutableUiState.update { it.copy(offline = offline) }
      }
    }
  }

  /**
   * Queues [reservationId]'s unsent proof again (#624), when its failure is
   * [UploadFailure.RETRYABLE]. Does nothing while that retry is under way, so a double tap retries
   * once. A failure, e.g. as the photo is no longer kept, marks the row so it says to send a new
   * proof instead; a retry that works moves the row to waiting to upload, through the queue.
   */
  fun retryProof(reservationId: String) {
    val current = mutableUiState.value
    val row = current.rows.find { it.reservationId == reservationId }
    if (
        row?.status != OverviewRowStatus.PROOF_NOT_SENT ||
            row.proofFailure != UploadFailure.RETRYABLE ||
            reservationId in current.retryingProofIds
    ) {
      return
    }
    mutableUiState.update {
      it.copy(
          retryingProofIds = it.retryingProofIds + reservationId,
          failedProofRetryIds = it.failedProofRetryIds - reservationId,
      )
    }
    viewModelScope.launch {
      proofUploadQueue.retry(reservationId).onFailure { error ->
        Log.w(TAG, "Trying the proof of $reservationId again failed", error)
        mutableUiState.update {
          it.copy(
              retryingProofIds = it.retryingProofIds - reservationId,
              failedProofRetryIds = it.failedProofRetryIds + reservationId,
          )
        }
      }
    }
  }

  /**
   * Called when the explorer cancels the reservation [reservationId], or, on an [OverviewRow.leave]
   * row, leaves its party, which keeps the reservation for the others. Does nothing unless it is
   * one of the rows and still [OverviewRowStatus.cancellable], nor when its [OverviewRow.leave] is
   * unknown, or while it is being cancelled, so a double tap cancels once, or while the device is
   * offline, since the cancel needs a connection. The row shows as cancelling until the listener
   * drops it. A failure, such as being offline, keeps the row and marks it failed, unless the row
   * left meanwhile; calling this again retries. Once it succeeds, the reservation's proof waiting
   * in the [ProofUploadQueue], if any, is cancelled too, since the rules would refuse it.
   */
  fun cancel(reservationId: String) {
    val current = mutableUiState.value
    val row =
        current.rows.find { it.reservationId == reservationId }?.takeIf { it.status.cancellable }
    // Without the explorer's membership, cancelling for everyone might not be theirs to do
    val leaving = row?.leave
    if (!online.value || reservationId in current.cancellingIds || leaving == null) return
    mutableUiState.update {
      it.copy(
          cancellingIds = it.cancellingIds + reservationId,
          failedCancelIds = it.failedCancelIds - reservationId,
      )
    }
    viewModelScope.launch {
      canceller.cancel(reservationId, explorerUid, leaving).onFailure {
        mutableUiState.update { state ->
          // A row that left meanwhile, e.g. rejected by the venue, has nothing to mark
          val shown = state.rows.any { row -> row.reservationId == reservationId }
          state.copy(
              cancellingIds = state.cancellingIds - reservationId,
              failedCancelIds =
                  if (shown) state.failedCancelIds + reservationId else state.failedCancelIds,
          )
        }
      }
    }
  }

  /** Called when the explorer asks to try again after a failure; does nothing otherwise. */
  fun retry() {
    if (mutableUiState.value.status != OverviewStatus.FAILED) return
    // Whether the device is offline doesn't depend on the overview
    mutableUiState.update { OverviewUiState(offline = it.offline) }
    listen()
  }

  /**
   * Listens to the explorer's reservations, their venues and their parties until the ViewModel is
   * cleared or listening fails. A reservation's quest doesn't change, so each quest is read once
   * per listening, and a missing one is remembered as missing.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun listen() {
    listening?.cancel()
    val quests = mutableMapOf<String, Quest?>()
    listening = viewModelScope.launch {
      reservationRepository
          .observeForExplorer(explorerUid)
          .map { reservations ->
            val active = activeReservations(reservations)
            quests +=
                readQuests(active.map { it.questId }.distinct().filterNot(quests::containsKey))
            active.mapNotNull { reservation ->
              quests[reservation.questId]?.let { reservation to it }
            }
          }
          .flatMapLatest { booked ->
            val reservations = booked.map { (reservation, _) -> reservation }
            // The rules refuse listening to a party until the server has the explorer's
            // membership. Joining or creating a party writes its reservation in the same batch, so
            // a reservation without a pending write has it; one with a pending write counts as just
            // the explorer, and this starts over once the server confirms the write. Only an
            // approved party has a proof, and an approved one always has the membership.
            val confirmed = reservations.filterNot { it.pendingWrite }
            val approved = reservations.filter { it.status == ReservationStatus.APPROVED }
            combine(
                venueRepository.observeVenues(reservations.map { it.venueId }.toSet()),
                partyRepository.observeParties(confirmed.map { it.id }),
                completionRepository.observeForReservations(approved.map { it.id }).flatMapLatest {
                    completions ->
                  proofSenders.observe(completions).map { completions to it }
                },
                combine(proofUploadQueue.waiting, proofUploadQueue.failed, ::QueuedProofs),
            ) { venues, parties, (completions, senders), queued ->
              val partySizes = parties.mapValues { (_, members) -> members.count { it.isJoined } }
              val leaves = leavesPartiesOf(reservations, parties, explorerUid)
              overviewRows(
                  booked,
                  venues,
                  partySizes,
                  proofsOf(completions),
                  senders,
                  leaves,
                  queued,
              )
            }
          }
          .catch {
            Log.w(TAG, "Listening to the reservations of $explorerUid failed", it)
            mutableUiState.update {
              OverviewUiState(status = OverviewStatus.FAILED, offline = it.offline)
            }
          }
          .collect { rows ->
            // A reservation that left the rows, e.g. once cancelled, is no longer cancelling
            val ids = rows.map { it.reservationId }.toSet()
            // A proof tried again leaves "not sent" once the queue lists it as waiting
            val notSent =
                rows
                    .filter { it.status == OverviewRowStatus.PROOF_NOT_SENT }
                    .map { it.reservationId }
            mutableUiState.update {
              it.copy(
                  status = OverviewStatus.LOADED,
                  rows = rows,
                  cancellingIds = it.cancellingIds intersect ids,
                  failedCancelIds = it.failedCancelIds intersect ids,
                  retryingProofIds = it.retryingProofIds intersect notSent.toSet(),
                  failedProofRetryIds = it.failedProofRetryIds intersect notSent.toSet(),
              )
            }
          }
    }
  }

  /** The quests with the ids [questIds], read in parallel; null for those that no longer exist. */
  private suspend fun readQuests(questIds: List<String>): Map<String, Quest?> = coroutineScope {
    questIds.map { id -> async { id to questRepository.getQuest(id) } }.awaitAll().toMap()
  }

  companion object {
    private const val TAG = "OverviewViewModel"

    /**
     * Builds the [OverviewViewModel] of the explorer [explorerUid], with the app's repositories.
     */
    fun factory(explorerUid: String): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        OverviewViewModel(
            explorerUid,
            ReservationRepositoryProvider.repository,
            QuestRepositoryProvider.repository,
            VenueRepositoryProvider.repository,
            PartyRepositoryProvider.repository,
            CompletionRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            ConnectivityRepositoryProvider.repository(this[APPLICATION_KEY]!!),
            ProofUploadQueueProvider.queue(this[APPLICATION_KEY]!!),
        )
      }
    }
  }
}

/**
 * The [ReservationStatus.isActive] reservations among [reservations], soonest slot first, then the
 * newest, ties going to the smallest id, so the order never depends on the repository's.
 */
internal fun activeReservations(reservations: List<Reservation>): List<Reservation> =
    reservations
        .filter { it.status.isActive }
        .sortedWith(
            compareBy<Reservation> { it.slotStart }
                .thenByDescending { it.createdAt }
                .thenBy { it.id }
        )

/**
 * The party's proof of each reservation, keyed by reservation id, from the [completions] of the
 * explorer's parties: one per reservation, whichever member sent it.
 */
internal fun proofsOf(completions: List<Completion>): Map<String, Completion> =
    completions.associateBy {
      it.reservationId
    }

/**
 * The photo proofs in the [ProofUploadQueue], by reservation id: those [waiting] to upload, and
 * those that [failed] for good, with why (#624).
 */
internal data class QueuedProofs(
    val waiting: Set<String> = emptySet(),
    val failed: Map<String, UploadFailure> = emptyMap(),
)

/**
 * The rows for the [booked] reservations and their quests, in their order, with the number of
 * joined members of each party from [partySizes], where the party's proof stands from [proofs], and
 * who sent it from [senders] when another member did, all keyed by reservation id. A reservation
 * whose venue isn't among [venues], because it no longer exists, has no row. A party missing from
 * [partySizes] counts as just the explorer, who is in every party they see here. Each row's
 * [OverviewRow.leave] comes from [leaves] ([leavesPartiesOf]); a reservation missing from it has a
 * null one. A reservation among [queued]'s waiting ones has its photo proof waiting to upload, and
 * one among its failed ones has a proof that wasn't sent.
 */
internal fun overviewRows(
    booked: List<Pair<Reservation, Quest>>,
    venues: List<Venue>,
    partySizes: Map<String, Int>,
    proofs: Map<String, Completion>,
    senders: Map<String, ProofSender> = emptyMap(),
    leaves: Map<String, Boolean> = emptyMap(),
    queued: QueuedProofs = QueuedProofs(),
): List<OverviewRow> {
  val venuesById = venues.associateBy { it.id }
  return booked.mapNotNull { (reservation, quest) ->
    venuesById[reservation.venueId]?.let { venue ->
      // A reservation with a pending write has no party yet (see listen()), so it counts as just
      // the explorer
      val partySize = partySizes[reservation.id] ?: 1
      val status = rowStatus(reservation, proofs, queued)
      overviewRow(reservation, quest, venue, partySize, status)
          .copy(
              proofSender = senders[reservation.id],
              leave = leaves[reservation.id],
              proofFailure =
                  queued.failed[reservation.id].takeIf {
                    status == OverviewRowStatus.PROOF_NOT_SENT
                  },
              completedAt =
                  proofs[reservation.id]?.submittedAt.takeIf {
                    status == OverviewRowStatus.COMPLETED
                  },
          )
    }
  }
}

/**
 * Where [reservation] stands: on its way to the server while it has a pending write, then with its
 * venue until approved, then with the proof in [proofs], which is on its way to the server while it
 * has a pending write. A proof among [waiting] is newer than the one the venue has, unless the
 * venue approved that one, which ends the quest.
 */
private fun rowStatus(
    reservation: Reservation,
    proofs: Map<String, Completion>,
    queued: QueuedProofs,
): OverviewRowStatus {
  val proof = proofs[reservation.id]
  return when {
    reservation.pendingWrite -> OverviewRowStatus.SENDING
    reservation.status != ReservationStatus.APPROVED -> OverviewRowStatus.WAITING
    reservation.id in queued.waiting && proof?.status != CompletionStatus.APPROVED ->
        OverviewRowStatus.UPLOAD_WAITING
    // Like a waiting one, a failed proof is newer than any the venue has, unless it approved one
    reservation.id in queued.failed && proof?.status != CompletionStatus.APPROVED ->
        OverviewRowStatus.PROOF_NOT_SENT
    proof?.pendingWrite == true -> OverviewRowStatus.SENDING
    else ->
        when (proof?.status) {
          null -> OverviewRowStatus.APPROVED
          CompletionStatus.PENDING -> OverviewRowStatus.PROOF_SENT
          CompletionStatus.APPROVED -> OverviewRowStatus.COMPLETED
          CompletionStatus.REJECTED -> OverviewRowStatus.PROOF_REJECTED
        }
  }
}

private fun overviewRow(
    reservation: Reservation,
    quest: Quest,
    venue: Venue,
    partySize: Int,
    status: OverviewRowStatus,
) =
    OverviewRow(
        reservationId = reservation.id,
        questId = quest.id,
        venueId = venue.id,
        questTitle = quest.title,
        reward = quest.reward,
        venueName = venue.name,
        address = venue.address,
        avatar = INITIALS_AVATAR(venue, venue.name),
        slotStart = reservation.slotStart,
        partySize = partySize,
        status = status,
    )
