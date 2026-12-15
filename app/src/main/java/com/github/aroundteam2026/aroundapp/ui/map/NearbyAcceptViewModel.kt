// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.bookQuest
import com.github.aroundteam2026.aroundapp.model.reservation.isActive
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.observeOnlineNow
import com.github.aroundteam2026.aroundapp.ui.venuepage.AcceptStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Where accepting each nearby quest stands, by quest id.
 *
 * @property acceptedQuestIds Quests the explorer has a pending or approved reservation for.
 * @property completedQuestIds Accepted quests whose proof the venue approved: they show as
 *   [AcceptStatus.COMPLETED].
 * @property unsentQuestIds Accepted quests whose reservation the server hasn't confirmed yet, as
 *   when it was booked just as the connection dropped: they show as [AcceptStatus.SENDING].
 * @property acceptingQuestIds Quests being booked right now.
 * @property failedQuestIds Quests whose last booking failed; accepting again retries.
 * @property refusalNotice Whether the server refused a booking the explorer hasn't been told about,
 *   as after the app was closed with it queued: the map says so once, then calls
 *   [NearbyAcceptViewModel.onRefusalNoticeShown].
 * @property available Whether quests can be accepted: not until the explorer's reservations are
 *   known, nor while they can't be read, so a quest already accepted isn't booked twice.
 * @property offline Whether the device is offline, as the app-wide offline banner says: accepting
 *   needs a connection.
 */
data class NearbyAcceptUiState(
    val acceptedQuestIds: Set<String> = emptySet(),
    val completedQuestIds: Set<String> = emptySet(),
    val unsentQuestIds: Set<String> = emptySet(),
    val acceptingQuestIds: Set<String> = emptySet(),
    val failedQuestIds: Set<String> = emptySet(),
    val refusalNotice: Boolean = false,
    val available: Boolean = false,
    val offline: Boolean = false,
) {
  /**
   * Whether "Accept quest" can be tapped: accepting is [available] and the device isn't [offline].
   */
  val canAccept: Boolean
    get() = available && !offline

  /** Where accepting the quest [questId] stands. */
  fun statusOf(questId: String): AcceptStatus =
      when (questId) {
        in unsentQuestIds -> AcceptStatus.SENDING
        in completedQuestIds -> AcceptStatus.COMPLETED
        in acceptedQuestIds -> AcceptStatus.ACCEPTED
        in acceptingQuestIds -> AcceptStatus.ACCEPTING
        in failedQuestIds -> AcceptStatus.FAILED
        else -> AcceptStatus.NONE
      }
}

/**
 * Accepts the map's nearby quests for the explorer [explorerUid], as a venue page's bar does.
 *
 * A quest with a reservation that still stands is accepted; one being booked stays so until the
 * server answers and its reservation is listed, and one the server hasn't confirmed is waiting to
 * send. Once the venue approved its proof, it is completed; if the proofs can't be read, a quest
 * not yet known to be completed stays accepted, until the approved reservations change and the
 * proofs are listened to again. A failed booking, or one the server refused later, shows as failed
 * until accepted again. Accepting is off while the reservations can't be read, until the map opens
 * again, and while [connectivityRepository] says the device is offline.
 */
@OptIn(ExperimentalCoroutinesApi::class) // for flatMapLatest
class NearbyAcceptViewModel(
    private val reservationRepository: ReservationRepository,
    private val completionRepository: CompletionRepository,
    private val userRepository: UserRepository,
    private val explorerUid: String,
    connectivityRepository: ConnectivityRepository,
    private val refusedWrites: RefusedWrites,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
  private val hearing = refusedWrites.hearing()
  private val _uiState =
      MutableStateFlow(
          NearbyAcceptUiState(
              failedQuestIds = refusedWrites.refusedQuests,
              refusalNotice = refusedWrites.hasUnreportedRefusal,
          )
      )
  /** Where accepting each nearby quest stands. */
  val uiState: StateFlow<NearbyAcceptUiState> = _uiState.asStateFlow()

  /** The explorer's reservations, as last listed; null until listed. */
  private var latest: List<Reservation>? = null

  /** The explorer's approved reservations, the only ones that can have a proof. */
  private val approvedIds = MutableStateFlow<Set<String>>(emptySet())

  /** The reservations whose proof the venue approved, as last listed. */
  private var completedIds: Set<String> = emptySet()

  /** Whether the device is online now: booking needs a connection, as from a venue's page. */
  private val online = connectivityRepository.observeOnlineNow(viewModelScope, TAG)

  /**
   * The quests whose reservation is being created and the backend hasn't answered yet. Firestore
   * lists such a write at once, so it doesn't count as accepted until the booking returns.
   */
  private val unconfirmed = mutableSetOf<String>()

  /**
   * The quests whose booking just failed. Firestore may still list the failed write, as pending, so
   * the quest doesn't count as accepted until no pending reservation is listed for it.
   */
  private val refusing = mutableSetOf<String>()

  init {
    connectivityRepository
        .observeOffline(TAG)
        .onEach { offline -> _uiState.update { it.copy(offline = offline) } }
        .launchIn(viewModelScope)
    // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
    viewModelScope.launch {
      reservationRepository
          .observeForExplorer(explorerUid)
          .catch { // NOSONAR
            Log.w(TAG, "Listening to the reservations of $explorerUid failed", it)
            _uiState.update { state -> state.copy(available = false) }
          }
          .collect { reservations ->
            latest = reservations
            approvedIds.value =
                reservations
                    .filter { it.status == ReservationStatus.APPROVED }
                    .map { it.id }
                    .toSet()
            // A failed write is over once Firestore no longer lists it as pending; an earlier
            // reservation of the quest, cancelled and still listed, doesn't keep it
            refusing.retainAll { quest ->
              reservations.any { it.questId == quest && it.status == ReservationStatus.PENDING }
            }
            show(fromListener = true)
          }
    }
    viewModelScope.launch {
      approvedIds
          .flatMapLatest { ids ->
            // Caught in here, a failure only ends this round: the next change listens again
            completionRepository.observeForReservations(ids).catch { // NOSONAR
              Log.w(TAG, "Listening to the proofs of $explorerUid failed", it)
            }
          }
          .collect { completions ->
            completedIds =
                completions
                    .filter { it.status == CompletionStatus.APPROVED }
                    .map { it.reservationId }
                    .toSet()
            show(fromListener = false)
          }
    }
  }

  /**
   * Shows what the reservations last listed: a quest with one that still stands is accepted, unless
   * its booking is [unconfirmed] or [refusing], and completed once each such reservation is in
   * [completedIds]. A reservation the server refused after the app wrote it shows as failed.
   *
   * Only a new list, [fromListener], turns accepting on: a booking's result can come back after
   * listening failed, and must leave accepting off.
   */
  private fun show(fromListener: Boolean) {
    val listed = latest ?: return
    hearing.refusedIn(listed)
    // All of them, not only the newly refused: the venue page may have heard the refusal first
    val refused = refusedWrites.refusedQuests
    val standing = listed.filter { it.status.isActive }
    val accepted = standing.map { it.questId }.toSet() - unconfirmed - refusing
    val unsent = standing.filter { it.pendingWrite }.map { it.questId }.toSet() intersect accepted
    // A quest booked twice stays accepted while one of its reservations is still to be completed
    val completed =
        standing
            .groupBy { it.questId }
            .filterValues { reservations -> reservations.all { it.id in completedIds } }
            .keys intersect accepted
    _uiState.update {
      it.copy(
          acceptedQuestIds = accepted,
          completedQuestIds = completed,
          unsentQuestIds = unsent,
          acceptingQuestIds = it.acceptingQuestIds - accepted - refused,
          failedQuestIds = it.failedQuestIds - accepted + refused,
          refusalNotice = it.refusalNotice || refusedWrites.hasUnreportedRefusal,
          available = it.available || fromListener,
      )
    }
  }

  /** Called once the map has told the explorer about [NearbyAcceptUiState.refusalNotice]. */
  fun onRefusalNoticeShown() {
    refusedWrites.markReported()
    _uiState.update { it.copy(refusalNotice = false) }
  }

  /**
   * Books [quest] as a pending reservation, with the explorer as its party's first member. Does
   * nothing while accepting is unavailable, or once the quest is accepted or being accepted, so a
   * double tap books once.
   */
  fun accept(quest: NearbyQuest) {
    val id = quest.questId
    val current = _uiState.value
    if (!current.available || id in current.acceptedQuestIds || id in current.acceptingQuestIds) {
      return
    }
    if (!online.value) {
      _uiState.update { it.copy(failedQuestIds = it.failedQuestIds + id) }
      return
    }
    _uiState.update {
      it.copy(
          acceptingQuestIds = it.acceptingQuestIds + id,
          failedQuestIds = it.failedQuestIds - id,
      )
    }
    unconfirmed += id
    refusing -= id
    viewModelScope.launch {
      val result =
          reservationRepository.bookQuest(userRepository, explorerUid, id, quest.venueId, clock())
      unconfirmed -= id
      result
          .onSuccess { reservationId ->
            // The quest stays "accepting" until the reservation shows up in the listener
            refusedWrites.record(reservationId, id)
            show(fromListener = false)
          }
          .onFailure {
            Log.w(TAG, "Accepting quest $id failed", it)
            refusing += id
            _uiState.update { state ->
              state.copy(
                  acceptingQuestIds = state.acceptingQuestIds - id,
                  failedQuestIds = state.failedQuestIds + id,
              )
            }
            show(fromListener = false)
          }
    }
  }

  companion object {
    private const val TAG = "NearbyAccept"

    /** Builds the ViewModel of the explorer [explorerUid] on the app's repositories. */
    fun factory(explorerUid: String): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        NearbyAcceptViewModel(
            ReservationRepositoryProvider.repository,
            CompletionRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            explorerUid,
            ConnectivityRepositoryProvider.repository(this[APPLICATION_KEY]!!),
            refusedWrites =
                RefusedWritesProvider.refusedWrites(this[APPLICATION_KEY]!!, explorerUid),
        )
      }
    }
  }
}
