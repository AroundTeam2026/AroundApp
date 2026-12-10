// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.joinparty

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.PARTY_CODE_LENGTH
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.TooManyPartyCodeLookupsException
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.party.partyCapacity
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.PartyPreview
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewRow
import com.github.aroundteam2026.aroundapp.ui.overview.overviewRows
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the Join a party screen of the explorer [explorerUid].
 *
 * It looks a party code up once it is long enough and shows the party it leads to, or why it can't
 * be joined. [join], the screen's button, joins the party found; with none found, it looks the
 * typed code up, which also retries a failed lookup. When a join is refused, it looks the party up
 * again to say why, e.g. that it filled up meanwhile. A join the server hasn't confirmed yet, e.g.
 * the device went offline, shows as [JoinPartyUiState.Join.SENDING] until it does, or until it
 * refuses it, which shows why as a join refused at once does.
 *
 * @param code A party code the screen opens with, as when the explorer tapped one in a chat: it is
 *   filled in and looked up at once, as if typed. Null for an empty field.
 */
class JoinPartyViewModel(
    private val explorerUid: String,
    private val reservationRepository: ReservationRepository,
    private val questRepository: QuestRepository,
    private val venueRepository: VenueRepository,
    private val partyRepository: PartyRepository,
    private val connectivityRepository: ConnectivityRepository,
    code: String? = null,
) : ViewModel() {
  private val mutableUiState = MutableStateFlow(JoinPartyUiState())
  /** What the screen shows now; the screen observes it. */
  val uiState: StateFlow<JoinPartyUiState> = mutableUiState.asStateFlow()

  private var lookingUp: Job? = null

  init {
    code?.let(::updateCode)
  }

  /**
   * Called when the explorer edits the party code to [code]. Looks it up once it has
   * [PARTY_CODE_LENGTH] characters besides spaces, dropping the lookup of the code it replaces.
   * Does nothing while joining or once joined.
   */
  fun updateCode(code: String) {
    if (mutableUiState.value.join != JoinPartyUiState.Join.IDLE) return
    lookingUp?.cancel()
    mutableUiState.update { it.copy(code = code, lookup = JoinPartyUiState.Lookup.Idle) }
    if (code.count { !it.isWhitespace() } >= PARTY_CODE_LENGTH) startLookup()
  }

  /**
   * Called when the explorer taps the button. Joins the party found; otherwise looks the typed code
   * up again, even a short one. Does nothing with an empty code, while joining, or once joined, so
   * a double tap joins once.
   */
  fun join() {
    val current = mutableUiState.value
    if (!current.canSubmit) return
    lookingUp?.cancel()
    val found = current.lookup as? JoinPartyUiState.Lookup.Found
    if (found == null) {
      startLookup()
      return
    }
    mutableUiState.update { it.copy(join = JoinPartyUiState.Join.JOINING) }
    viewModelScope.launch { joinParty(found.party) }
  }

  private fun startLookup() {
    mutableUiState.update { it.copy(lookup = JoinPartyUiState.Lookup.Looking) }
    val code = mutableUiState.value.code
    lookingUp = viewModelScope.launch {
      val result = lookUp { reservationRepository.findReservationIdByCode(code).getOrThrow() }
      mutableUiState.update { it.copy(lookup = result) }
    }
  }

  /** Adds the explorer to [party]; if that fails, shows why. */
  private suspend fun joinParty(party: OverviewRow) {
    partyRepository
        .join(party.reservationId, explorerUid)
        .onSuccess { confirmation ->
          val join =
              when (confirmation) {
                WriteConfirmation.CONFIRMED -> JoinPartyUiState.Join.JOINED
                WriteConfirmation.QUEUED -> JoinPartyUiState.Join.SENDING
              }
          mutableUiState.update { it.copy(join = join) }
          if (join == JoinPartyUiState.Join.SENDING) awaitConfirmation(party.reservationId)
        }
        .onFailure { failure ->
          Log.w(TAG, "Joining the party of ${party.reservationId} failed", failure)
          showRefusal(party.reservationId, failure)
        }
  }

  /**
   * Waits until the server answers the join of [reservationId], which the explorer's own membership
   * says: it loses its pending write once the server accepts it, and goes back to what the server
   * has, none or a withdrawn one, if it refuses. Then shows it as joined, or why it was refused, as
   * for a join refused at once. If the membership can't be listened to, the join stays "waiting to
   * send": Firestore still sends it.
   */
  private suspend fun awaitConfirmation(reservationId: String) {
    val answered =
        try {
          partyRepository.observeMembership(reservationId, explorerUid).first {
            it == null || !it.pendingWrite
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.w(TAG, "Waiting for the server to confirm the join of $reservationId failed", e)
          return
        }
    if (answered?.isJoined == true) {
      mutableUiState.update { it.copy(join = JoinPartyUiState.Join.JOINED) }
    } else {
      Log.w(TAG, "The server refused the queued join of $reservationId")
      showRefusal(reservationId, IllegalStateException("The join of $reservationId was refused"))
    }
  }

  /**
   * Shows why the join of [reservationId] was refused, and lets the explorer type a code again. The
   * rules refuse a full, ended or already joined party alike: look it up again to tell which, or
   * tell [failure] if the party still looks open.
   */
  private suspend fun showRefusal(reservationId: String, failure: Throwable) {
    var lookup = lookUp { reservationId }
    if (lookup is JoinPartyUiState.Lookup.Found) lookup = refusalFor(failure)
    mutableUiState.update { it.copy(lookup = lookup, join = JoinPartyUiState.Join.IDLE) }
  }

  /**
   * The status of the explorer's membership in the party of [reservationId], or null if they have
   * none. Only a party's members can read its memberships, so for anyone else the read is refused,
   * which also reads as no membership.
   */
  private suspend fun membershipOf(reservationId: String): PartyMemberStatus? =
      try {
        partyRepository
            .observeMembers(reservationId)
            .first()
            .firstOrNull { it.uid == explorerUid }
            ?.status
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        null
      }

  /** The party whose reservation id [reservationId] gives, or why it can't be joined. */
  private suspend fun lookUp(reservationId: suspend () -> String): JoinPartyUiState.Lookup =
      try {
        val preview = reservationRepository.getPartyPreview(reservationId()).getOrThrow()
        when (preview.reservation.status) {
          ReservationStatus.APPROVED -> refused(JoinPartyUiState.Error.Closed)
          ReservationStatus.REJECTED,
          ReservationStatus.CANCELLED -> refused(JoinPartyUiState.Error.Ended)
          ReservationStatus.PENDING -> openParty(preview)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        refusalFor(e)
      }

  /**
   * The pending party of [preview], found if the explorer isn't in it and it has room, with its
   * quest and venue.
   */
  private suspend fun openParty(preview: PartyPreview): JoinPartyUiState.Lookup {
    val reservation = preview.reservation
    val quest = questRepository.getQuest(reservation.questId)
    val venue = venueRepository.getVenue(reservation.venueId)
    val membership = membershipOf(reservation.id)
    return when {
      quest == null || venue == null -> refused(JoinPartyUiState.Error.Ended)
      membership == PartyMemberStatus.JOINED -> refused(JoinPartyUiState.Error.AlreadyJoined)
      membership == PartyMemberStatus.WITHDRAWN -> refused(JoinPartyUiState.Error.Left)
      preview.joinedCount >= quest.partyCapacity ->
          refused(JoinPartyUiState.Error.Full(preview.joinedCount, quest.partyCapacity))
      else -> {
        val counts = mapOf(reservation.id to preview.joinedCount)
        val row = overviewRows(listOf(reservation to quest), listOf(venue), counts, emptyMap())
        JoinPartyUiState.Lookup.Found(row.single())
      }
    }
  }

  /**
   * The refusal a failed read or join stands for: no such party, too many codes tried, offline, or
   * none of those.
   */
  private suspend fun refusalFor(failure: Throwable): JoinPartyUiState.Lookup.Refused =
      refused(
          when {
            failure is NoSuchElementException -> JoinPartyUiState.Error.NotFound
            failure is TooManyPartyCodeLookupsException -> JoinPartyUiState.Error.TooManyTries
            !connectivityRepository.isOnline.first() -> JoinPartyUiState.Error.Offline
            else -> JoinPartyUiState.Error.Failed
          }
      )

  private fun refused(error: JoinPartyUiState.Error) = JoinPartyUiState.Lookup.Refused(error)

  companion object {
    private const val TAG = "JoinPartyViewModel"

    /**
     * Builds the [JoinPartyViewModel] of the explorer [explorerUid], with the app's repositories,
     * opening with [code] filled in if given.
     */
    fun factory(explorerUid: String, code: String? = null): ViewModelProvider.Factory =
        viewModelFactory {
          initializer {
            JoinPartyViewModel(
                explorerUid,
                ReservationRepositoryProvider.repository,
                QuestRepositoryProvider.repository,
                VenueRepositoryProvider.repository,
                PartyRepositoryProvider.repository,
                ConnectivityRepositoryProvider.repository(this[APPLICATION_KEY]!!),
                code,
            )
          }
        }
  }
}
