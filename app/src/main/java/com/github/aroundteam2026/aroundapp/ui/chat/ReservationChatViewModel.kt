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
import com.github.aroundteam2026.aroundapp.model.party.creatorFirst
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Holds the chat between the party and the venue of [reservationId] as the signed-in user sees it:
 * a party member, or the venue if [role] is [Role.VENUE].
 *
 * It closes by itself as [ChatViewModel]'s does, at once when the reservation is cancelled, and
 * shows as closed without messages once the reservation isn't the user's, e.g. after they left the
 * party. A failing listener, or nobody signed in, gives [ChatStatus.FAILED] until [retry]; a name,
 * picture or quest title that can't be read is only left out. Sending goes through [ChatDraft]. A
 * pending message the server refuses once the phone reconnects, e.g. as the chat closed meanwhile,
 * stays shown as [ReservationChatMessageItem.notSent] while this ViewModel lives (#1036); if the
 * chat is still open, its text also comes back to the input with
 * [ReservationChatUiState.sendFailed], as in [ChatViewModel].
 *
 * The venue also gets what its screen's header shows: the quest's title, read again only when the
 * reservation changes, and the party's leader, named as in the venue's Messages, its size and the
 * slot. A member sees the chat under the quest in Quest details, so their state leaves the title
 * out and the quest is never read for them.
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
    private val questRepository: QuestRepository,
    pictureRepository: UserPictureRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  /** Bumped by [retry]: each new value restarts the listeners. */
  private val retries = MutableStateFlow(0)

  private val draft = ChatDraft(viewModelScope)

  /** The messages the server refused after they waited to send, oldest first (#1036). */
  private val notSent = MutableStateFlow<List<ReservationChatMessage>>(emptyList())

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
              notSent,
          ) { heard, pictures, input, sendFailed, notSent ->
            heard
                .toUiState(pictures, notSent, forVenue = role == Role.VENUE)
                .copy(input = input, sendFailed = sendFailed)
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
    val uid = authRepository.currentUserId.value ?: return
    if (state.status != ChatStatus.LOADED || state.closed) return
    draft.send { text ->
      val sentAt = clock()
      chatRepository.send(reservationId, text, onRefusedLater = { refused(uid, text, sentAt) })
    }
  }

  /**
   * Keeps [text], sent by [uid] at [sentAt] and then refused by the server, on screen as not sent,
   * and gives it back to send again if the chat is still open.
   */
  private fun refused(uid: String, text: String, sentAt: Long) {
    Log.w(TAG, "A message that waited to send in the chat of $reservationId was refused")
    notSent.update {
      it + ReservationChatMessage("$NOT_SENT_ID_PREFIX${it.size}", uid, role, text, sentAt)
    }
    if (!uiState.value.closed) draft.giveBack(text)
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
                        partyOf(reservation),
                        venueOf(reservation),
                        questTitleOf(reservation),
                    ) { messages, party, venue, questTitle ->
                      Heard(
                          ChatStatus.LOADED,
                          uid,
                          reservation,
                          messages,
                          party,
                          venue,
                          questTitle,
                      )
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
   * The profiles of everyone who was ever in [reservation]'s party, by uid, since a member who left
   * may have written messages, how many are in it now, and who made it. Empty if the party can't be
   * read.
   */
  private fun partyOf(reservation: Reservation): Flow<Party> =
      partyRepository
          .observeMembers(reservationId)
          .map { members ->
            Members(
                uids = members.map { it.uid }.toSet(),
                joined = members.count { it.isJoined },
                leaderUid = members.creatorFirst(reservation).firstOrNull()?.uid,
            )
          }
          .distinctUntilChanged()
          .flatMapLatest { (uids, joined, leaderUid) ->
            userRepository.observeProfiles(uids).map { Party(it, joined, leaderUid) }
          }
          .catch {
            Log.w(TAG, "Listening to the party of $reservationId failed", it)
            emit(Party())
          }

  /**
   * The title of [reservation]'s quest for the venue, read again only when the reservation changes;
   * null for a member, or if the quest is gone or can't be read.
   */
  private fun questTitleOf(reservation: Reservation): Flow<String?> =
      if (role != Role.VENUE) flowOf(null)
      else
          flow { emit(questRepository.getQuest(reservation.questId)?.title) }
              .catch {
                Log.w(TAG, "Reading the quest ${reservation.questId} failed", it)
                emit(null)
              }

  // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
  /** The venue of [reservation], or null if it can't be read. */
  private fun venueOf(reservation: Reservation): Flow<Venue?> =
      venueRepository.observeVenue(reservation.venueId).catch { // NOSONAR
        Log.w(TAG, "Listening to the venue ${reservation.venueId} failed", it)
        emit(null)
      }

  /** Who was ever in the party, how many are [joined] now, and the uid of who made it, if known. */
  private data class Members(val uids: Set<String>, val joined: Int, val leaderUid: String?)

  /**
   * The [profiles] of everyone who was ever in the party, by uid, the [joined] count, and the uid
   * of its leader, who made the reservation.
   */
  private data class Party(
      val profiles: Map<String, User?> = emptyMap(),
      val joined: Int = 0,
      val leaderUid: String? = null,
  )

  /** What was heard about the chat at [now], in epoch milliseconds, as [myUid]. */
  private data class Heard(
      val status: ChatStatus,
      val myUid: String? = null,
      val reservation: Reservation? = null,
      val messages: List<ReservationChatMessage> = emptyList(),
      val party: Party = Party(),
      val venue: Venue? = null,
      val questTitle: String? = null,
      val now: Long = 0,
  ) {
    /** Where the pictures of the party and the venue are. */
    val pictureUrls: List<String>
      get() = party.profiles.values.mapNotNull { it?.pictureUrl } + listOfNotNull(venue?.pictureUrl)

    private val venueName = venue?.name?.ifBlank { null }

    /**
     * The leader's name as their profile says now, as the venue's Messages show it, or else as
     * stored with the reservation, e.g. while the profiles are still loading.
     */
    private val leaderName =
        party.leaderUid?.let(party.profiles::get)?.displayName?.ifBlank { null }
            ?: reservation?.explorerName?.ifBlank { null }

    /**
     * The state the screen shows, with the downloaded [pictures] keyed by location and the
     * [notSent] messages among the others, by when they were sent, to the venue if [forVenue].
     */
    fun toUiState(
        pictures: Map<String, ImageBitmap>,
        notSent: List<ReservationChatMessage>,
        forVenue: Boolean,
    ): ReservationChatUiState {
      if (status != ChatStatus.LOADED) return ReservationChatUiState(status = status)
      val closesAt = reservation?.chatClosesAt
      val open = reservation?.isChatOpenAt(now) == true
      return ReservationChatUiState(
          status = status,
          messages =
              (messages.map { it.toItem(pictures) } +
                      notSent.map { it.toItem(pictures).copy(notSent = true) })
                  .sortedBy { it.sentAt },
          venueName = venueName,
          timeLeft = if (open && closesAt != null) (closesAt - now).milliseconds else Duration.ZERO,
          closesAt = closesAt,
          closed = !open,
          forVenue = forVenue,
          questTitle = questTitle?.ifBlank { null },
          leaderName = leaderName,
          partySize = party.joined,
          slotStart = reservation?.slotStart,
      )
    }

    private fun ReservationChatMessage.toItem(
        pictures: Map<String, ImageBitmap>
    ): ReservationChatMessageItem {
      val fromVenue = senderRole == Role.VENUE
      val member = party.profiles[senderUid]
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

    /** Starts the ids of the not-sent messages, which no stored message id can. */
    private const val NOT_SENT_ID_PREFIX = "not-sent-"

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
            QuestRepositoryProvider.repository,
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
        )
      }
    }
  }
}
