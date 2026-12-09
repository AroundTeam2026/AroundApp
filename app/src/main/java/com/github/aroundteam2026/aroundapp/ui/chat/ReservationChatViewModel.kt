// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.chatClosesAt
import com.github.aroundteam2026.aroundapp.model.chat.isChatOpenAt
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.observeProfiles
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Holds the chat between the party and the venue of [reservationId], as the signed-in user sees it:
 * a member of the party, or the venue if [role] is [Role.VENUE].
 *
 * The chat closes by itself, as [ChatViewModel]'s does, and at once when the reservation is
 * cancelled. It also shows as closed, without messages, when the reservation isn't among the
 * user's, e.g. after they left the party. A failing listener of the reservation or the messages, or
 * nobody signed in, gives [ChatStatus.FAILED] until [retry]. A name or picture that can't be read
 * is only left out.
 *
 * Sending works as in [ChatViewModel]: see [ChatDraft].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReservationChatViewModel(
    private val reservationId: String,
    private val role: Role,
    private val authRepository: AuthRepository,
    private val chatRepository: ReservationChatRepository,
    private val reservationRepository: ReservationRepository,
    private val partyRepository: PartyRepository,
    private val userRepository: UserRepository,
    private val venueRepository: VenueRepository,
    pictureRepository: UserPictureRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  /** Bumped by [retry]: each new value restarts the listeners. */
  private val retries = MutableStateFlow(0)

  private val draft = ChatDraft(viewModelScope)

  /** The pictures of the party and the venue, each downloaded once. */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decode)

  /** What the screen shows now; the screen observes it. */
  val uiState: StateFlow<ReservationChatUiState> =
      combine(
              combine(authRepository.currentUserId, retries) { uid, _ -> uid }
                  .flatMapLatest { uid ->
                    // Signed out, e.g. the session ended: there is nobody to read the chat as
                    if (uid == null) flowOf(Heard(ChatStatus.FAILED))
                    else listen(uid).onStart { emit(Heard(ChatStatus.LOADING)) }
                  }
                  .onEach { heard -> pictures.load(heard.pictureUrls) },
              pictures.pictures,
              draft.text,
              draft.sendFailed,
          ) { heard, pictures, input, sendFailed ->
            heard.toUiState(pictures).copy(input = input, sendFailed = sendFailed)
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              ReservationChatUiState(),
          )

  /** Replaces the message being written with [text]. */
  fun setInput(text: String) = draft.set(text)

  /**
   * Sends the message being written, as [ChatDraft.send] does. Does nothing while the chat isn't
   * loaded or is closed, or once signed out.
   */
  fun send() {
    val state = uiState.value
    if (authRepository.currentUserId.value == null) return
    if (state.status != ChatStatus.LOADED || state.closed) return
    draft.send { text -> chatRepository.send(reservationId, text) }
  }

  /** Clears [ReservationChatUiState.sendFailed], once the screen has shown it. */
  fun clearSendError() = draft.clearError()

  /** Listens again after [ChatStatus.FAILED]; does nothing otherwise. */
  fun retry() {
    if (uiState.value.status == ChatStatus.FAILED) retries.update { it + 1 }
  }

  /** The chat as [uid] sees it, again at each change and each minute until it closes. */
  private fun listen(uid: String): Flow<Heard> =
      reservationOf(uid)
          .flatMapLatest { reservation ->
            if (reservation == null) flowOf(Heard(ChatStatus.LOADED, uid))
            else
                combine(
                        chatRepository.observeMessages(reservationId),
                        partyProfiles(),
                        venueOf(reservation),
                    ) { messages, party, venue ->
                      Heard(ChatStatus.LOADED, uid, reservation, messages, party, venue)
                    }
                    // Here too, so the reservation is still watched: for a member who leaves the
                    // party, the messages can fail before the reservation goes, which closes the
                    // chat
                    .orFailed()
          }
          .untilClosed(clock) { heard ->
            // A chat that isn't open, e.g. of a cancelled reservation, has no closing to wait for
            heard.reservation?.takeIf { it.status == ReservationStatus.APPROVED }?.chatClosesAt
          }
          .map { (heard, now) -> heard.copy(now = now) }
          .orFailed()

  /** Ends in [ChatStatus.FAILED] when the backend stops a listener, which makes its flow throw. */
  private fun Flow<Heard>.orFailed(): Flow<Heard> = catch {
    Log.w(TAG, "Listening to the chat of $reservationId failed", it)
    emit(Heard(ChatStatus.FAILED))
  }

  /** The reservation among those of [uid], or null if it isn't one of them. */
  private fun reservationOf(uid: String): Flow<Reservation?> {
    val reservations =
        if (role == Role.VENUE) reservationRepository.observeForVenue(uid)
        else reservationRepository.observeForExplorer(uid)
    return reservations
        .map { all -> all.find { it.id == reservationId } }
        // Another reservation changing mustn't restart this chat's listeners
        .distinctUntilChanged()
  }

  /**
   * The profiles of everyone who was ever in the party, by uid: a member who left may have written
   * messages. Empty if the party can't be read.
   */
  private fun partyProfiles(): Flow<Map<String, User?>> =
      partyRepository
          .observeMembers(reservationId)
          .map { members -> members.map { it.uid }.toSet() }
          .distinctUntilChanged()
          .flatMapLatest { userRepository.observeProfiles(it) }
          .catch {
            Log.w(TAG, "Listening to the party of $reservationId failed", it)
            emit(emptyMap())
          }

  /** The venue of [reservation], or null if it can't be read. */
  // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
  private fun venueOf(reservation: Reservation): Flow<Venue?> =
      venueRepository.observeVenue(reservation.venueId).catch { // NOSONAR
        Log.w(TAG, "Listening to the venue ${reservation.venueId} failed", it)
        emit(null)
      }

  /** What was heard about the chat at [now], in epoch milliseconds, as [myUid]. */
  private data class Heard(
      val status: ChatStatus,
      val myUid: String? = null,
      val reservation: Reservation? = null,
      val messages: List<ReservationChatMessage> = emptyList(),
      val party: Map<String, User?> = emptyMap(),
      val venue: Venue? = null,
      val now: Long = 0,
  ) {
    /** Where the pictures of the party and the venue are. */
    val pictureUrls: List<String>
      get() = party.values.mapNotNull { it?.pictureUrl } + listOfNotNull(venue?.pictureUrl)

    private val venueName = venue?.name?.ifBlank { null }

    /** The state the screen shows, with the downloaded [pictures] keyed by location. */
    fun toUiState(pictures: Map<String, ImageBitmap>): ReservationChatUiState {
      if (status != ChatStatus.LOADED) return ReservationChatUiState(status = status)
      val closesAt = reservation?.chatClosesAt
      val open = reservation?.isChatOpenAt(now) == true
      return ReservationChatUiState(
          status = status,
          messages = messages.map { it.toItem(pictures) },
          venueName = venueName,
          timeLeft = if (open && closesAt != null) (closesAt - now).milliseconds else Duration.ZERO,
          closesAt = closesAt,
          closed = !open,
      )
    }

    private fun ReservationChatMessage.toItem(
        pictures: Map<String, ImageBitmap>
    ): ReservationChatMessageItem {
      val fromVenue = senderRole == Role.VENUE
      val member = party[senderUid]
      val pictureUrl = if (fromVenue) venue?.pictureUrl else member?.pictureUrl
      return ReservationChatMessageItem(
          id = id,
          text = text,
          sentAt = sentAt,
          mine = senderUid == myUid,
          fromVenue = fromVenue,
          senderName = if (fromVenue) venueName else member?.displayName?.ifBlank { null },
          senderPicture = pictureUrl?.let(pictures::get),
          pending = pendingWrite,
      )
    }
  }

  companion object {
    private const val TAG = "ReservationChatVM"

    /** How long the listeners outlive the screen, so a quick rotation doesn't restart them. */
    private const val STOP_TIMEOUT_MS = 5_000L

    /**
     * Builds the ViewModel of the chat of [reservationId] on the app's repositories, for a member
     * of the party or, if [role] is [Role.VENUE], for the venue.
     *
     * @param chatRepository The reservations' chats: the app's
     *   `ReservationChatRepositoryProvider`'s, or a fake in tests.
     */
    fun factory(
        reservationId: String,
        role: Role,
        chatRepository: ReservationChatRepository,
    ): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        ReservationChatViewModel(
            reservationId,
            role,
            AuthRepositoryProvider.repository,
            chatRepository,
            ReservationRepositoryProvider.repository,
            PartyRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            VenueRepositoryProvider.repository,
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
        )
      }
    }
  }
}
