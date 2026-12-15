// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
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
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.map.INITIALS_AVATAR
import com.github.aroundteam2026.aroundapp.ui.map.venuePicture
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.observeOnlineNow
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSenders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the Quests tab's overview of the quests the explorer [explorerUid] accepted: their pending
 * and approved reservations, each with its quest, venue and party, which it listens to, and the
 * party's proof.
 *
 * Rows follow every change, including a photo proof queued in [proofUploadQueue] (waiting to
 * upload, or not sent once it failed for good) and which member sent the party's proof. If anything
 * fails, including after sign-out, it shows [OverviewStatus.FAILED] until [retry]. Offline, the
 * listeners answer from Firestore's cache, so the tab still lists what it loaded before, but
 * [cancel] is off. The party of a reservation the server hasn't confirmed, e.g. a join made
 * offline, isn't listened to, as the rules would refuse it.
 *
 * Each venue's picture downloads through [pictureRepository], decoded by [decodePicture]; until it
 * arrives, if it fails, or without a repository, its rows show the venue's initials. A failed one
 * is tried again once the device is back online, or on the next change to the venues or
 * reservations.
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
    pictureRepository: UserPictureRepository? = null,
    decodePicture: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  private val _uiState = MutableStateFlow(OverviewUiState())
  /** What the overview shows now; the screen observes it. */
  val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

  private var listening: Job? = null

  /** Who sent the proofs; the rows don't wait for their profiles to name them. */
  private val proofSenders = ProofSenders(userRepository, explorerUid)

  /** The venues' pictures, each downloaded once. */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decodePicture)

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
        _uiState.update { it.copy(offline = offline) }
        // A picture that failed offline is tried again once back online
        if (!offline) pictures.load(pictures.failed.value)
      }
    }
  }

  /**
   * Queues [reservationId]'s unsent proof again, when its failure is [UploadFailure.RETRYABLE].
   *
   * Does nothing while that retry is under way, so a double tap retries once. A failure, e.g. as
   * the photo is no longer kept, marks the row so it asks for a new proof; a retry that works moves
   * the row to waiting to upload.
   */
  fun retryProof(reservationId: String) {
    val current = _uiState.value
    val row = current.rows.find { it.reservationId == reservationId }
    if (
        row?.status != OverviewRowStatus.PROOF_NOT_SENT ||
            row.proofFailure != UploadFailure.RETRYABLE ||
            reservationId in current.retryingProofIds
    ) {
      return
    }
    _uiState.update {
      it.copy(
          retryingProofIds = it.retryingProofIds + reservationId,
          failedProofRetryIds = it.failedProofRetryIds - reservationId,
      )
    }
    viewModelScope.launch {
      proofUploadQueue.retry(reservationId).onFailure { error ->
        Log.w(TAG, "Trying the proof of $reservationId again failed", error)
        _uiState.update {
          it.copy(
              retryingProofIds = it.retryingProofIds - reservationId,
              failedProofRetryIds = it.failedProofRetryIds + reservationId,
          )
        }
      }
    }
  }

  /**
   * Cancels the reservation [reservationId] or, on an [OverviewRow.leave] row, leaves its party,
   * which keeps the reservation for the others.
   *
   * Does nothing unless its row is [OverviewRowStatus.cancellable] with a known
   * [OverviewRow.leave], while it is already cancelling, so a double tap cancels once, or offline.
   * The row shows as cancelling until the listener drops it; a failure marks it failed, and calling
   * again retries. Once it works, the reservation's queued proof is cancelled too, as the rules
   * would refuse it.
   */
  fun cancel(reservationId: String) {
    val current = _uiState.value
    val row =
        current.rows.find { it.reservationId == reservationId }?.takeIf { it.status.cancellable }
    // Without the explorer's membership, cancelling for everyone might not be theirs to do
    val leaving = row?.leave
    if (!online.value || reservationId in current.cancellingIds || leaving == null) return
    _uiState.update {
      it.copy(
          cancellingIds = it.cancellingIds + reservationId,
          failedCancelIds = it.failedCancelIds - reservationId,
      )
    }
    viewModelScope.launch {
      canceller.cancel(reservationId, explorerUid, leaving).onFailure {
        _uiState.update { state ->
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
    if (_uiState.value.status != OverviewStatus.FAILED) return
    // Whether the device is offline doesn't depend on the overview
    _uiState.update { OverviewUiState(offline = it.offline) }
    listen()
  }

  /**
   * Listens to the explorer's reservations, their quests, venues and parties until the ViewModel is
   * cleared or listening fails. A venue can edit a reserved quest's title and reward, so the quests
   * are listened to, not read once; a reservation whose quest is gone is left out.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun listen() {
    listening?.cancel()
    listening = viewModelScope.launch {
      reservationRepository
          .observeForExplorer(explorerUid)
          .map(::activeReservations)
          .flatMapLatest { active ->
            // The rules refuse listening to a party until the server has the explorer's
            // membership. Joining or creating a party writes its reservation in the same batch, so
            // a reservation without a pending write has it; one with a pending write counts as just
            // the explorer, and this starts over once the server confirms the write. Only an
            // approved party has a proof, and an approved one always has the membership.
            val confirmed = active.filterNot { it.pendingWrite }
            val approved = active.filter { it.status == ReservationStatus.APPROVED }
            combine(
                questRepository.observeQuests(active.map { it.questId }.toSet()),
                venueRepository
                    .observeVenues(active.map { it.venueId }.toSet())
                    .onEach { venues -> pictures.load(venues.mapNotNull { it.pictureUrl }) }
                    .combine(pictures.pictures, ::Pair),
                partyRepository.observeParties(confirmed.map { it.id }),
                completionRepository.observeForReservations(approved.map { it.id }).flatMapLatest {
                    completions ->
                  proofSenders.observe(completions).map { completions to it }
                },
                combine(proofUploadQueue.waiting, proofUploadQueue.failed, ::QueuedProofs),
            ) { quests, (venues, loaded), parties, (completions, senders), queued ->
              val questsById = quests.associateBy { it.id }
              val booked = active.mapNotNull { reservation ->
                questsById[reservation.questId]?.let { reservation to it }
              }
              val partySizes = parties.mapValues { (_, members) -> members.count { it.isJoined } }
              val leaves = leavesPartiesOf(booked.map { it.first }, parties, explorerUid)
              overviewRows(
                      booked,
                      venues,
                      partySizes,
                      proofsOf(completions),
                      senders,
                      leaves,
                      queued,
                  )
                  .withPictures(venues, loaded)
            }
          }
          .catch {
            Log.w(TAG, "Listening to the reservations of $explorerUid failed", it)
            _uiState.update {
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
            _uiState.update {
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
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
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
 * those that [failed] for good, with why.
 */
internal data class QueuedProofs(
    val waiting: Set<String> = emptySet(),
    val failed: Map<String, UploadFailure> = emptyMap(),
)

/**
 * The rows of the [booked] reservations and their quests, in order. [partySizes], [proofs],
 * [senders] and [leaves] are keyed by reservation id, and [queued] gives the queued photo proofs.
 * The rows show their venues' initials; see [withPictures].
 *
 * A reservation whose venue is missing from [venues] has no row, a party missing from [partySizes]
 * counts as just the explorer, and a reservation missing from [leaves] gets a null
 * [OverviewRow.leave].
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
 * These rows with the picture of each one's venue, among [venues], from the downloaded [pictures],
 * keyed by location. A row whose venue has none there keeps its initials.
 */
private fun List<OverviewRow>.withPictures(
    venues: List<Venue>,
    pictures: Map<String, ImageBitmap>,
): List<OverviewRow> {
  val venuesById = venues.associateBy { it.id }
  return map { row ->
    venuePicture(venuesById[row.venueId], pictures)?.let { row.copy(avatar = it) } ?: row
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
