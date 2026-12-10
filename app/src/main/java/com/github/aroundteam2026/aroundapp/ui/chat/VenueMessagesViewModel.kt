// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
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
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatSummary
import com.github.aroundteam2026.aroundapp.model.chat.isOpenAt
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.creatorFirst
import com.github.aroundteam2026.aroundapp.model.party.observeJoinedMembers
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.observeProfiles
import com.github.aroundteam2026.aroundapp.ui.Retries
import com.github.aroundteam2026.aroundapp.ui.everyMinute
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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

/**
 * The signed-in venue's open chats, for its Messages (#873): the chats of its approved reservations
 * that have a message, newest message first, each with the party's leader, the quest and the newest
 * message, following them as they change. A chat leaves the list at the first tick of [now] (epoch
 * milliseconds, every minute by default) after it closes, and at once when its reservation is
 * cancelled. If the chats can't be read, the state says so, and [retry] listens again.
 *
 * The leader is who made the reservation, named by their profile or else as stored with the
 * reservation. A profile or picture that can't be read leaves the row without it, but the
 * reservations, quests and parties are needed to build any row: if one can't be read, the list
 * fails. The pictures of the listed leaders are downloaded through [pictureRepository], each once,
 * and decoded by [decode]; one that failed is tried again whenever the list changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VenueMessagesViewModel(
    private val authRepository: AuthRepository,
    private val chatRepository: ReservationChatRepository,
    private val reservationRepository: ReservationRepository,
    private val questRepository: QuestRepository,
    private val partyRepository: PartyRepository,
    private val userRepository: UserRepository,
    pictureRepository: UserPictureRepository,
    private val now: Flow<Long> = everyMinute(),
    decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  private val retries = Retries()

  /** The leaders' pictures, each downloaded once and tried again after a failure. */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decode)

  /** What the screen shows now; the screen observes it. */
  val uiState: StateFlow<VenueMessagesUiState> =
      retries
          .listening(VenueMessagesUiState(status = ChatStatus.LOADING)) {
            authRepository.currentUserId.flatMapLatest { venueId ->
              // Signed out, e.g. the session ended: there are no chats to read
              if (venueId == null) flowOf(VenueMessagesUiState(status = ChatStatus.FAILED))
              else listen(venueId)
            }
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              VenueMessagesUiState(),
          )

  /** Listens to the chats again, after they couldn't be read. */
  fun retry() = retries.retry()

  /**
   * The chats of the venue [venueId], from its open chats, reservations, quests and parties, and
   * the leaders' profiles. A failing listener gives a failed list.
   *
   * The parties are read again only when the chats to read change, not on every message, and the
   * profiles only when the leaders change. Right after they do, the parties and profiles are still
   * the old ones: the list waits for the new ones rather than show a row without its leader.
   */
  private fun listen(venueId: String): Flow<VenueMessagesUiState> = channelFlow {
    // One listener each, shared by the list and the parties and profiles to read
    val chats =
        chatRepository.observeOpenChatsOf(venueId).shareIn(this, SharingStarted.Eagerly, replay = 1)
    val reservations =
        reservationRepository
            .observeForVenue(venueId)
            .shareIn(this, SharingStarted.Eagerly, replay = 1)
    val parties =
        partyRepository
            .observeJoinedMembers(chats.map { list -> list.mapTo(HashSet()) { it.reservationId } })
            .shareIn(this, SharingStarted.Eagerly, replay = 1)
    val profiles =
        combine(parties, reservations, ::leaderUidsOf).distinctUntilChanged().flatMapLatest {
          userRepository.observeProfiles(it)
        }
    combine(
            combine(chats, parties, reservations, ::Heard),
            questRepository.observeQuestsByVenue(venueId),
            profiles,
            pictures.pictures,
            now,
        ) { heard, quests, profiles, pictures, time ->
          heard
              .takeIf { it.isConsistentWith(profiles) }
              ?.toUiState(venueId, quests, profiles, pictures, time)
        }
        .filterNotNull()
        .onEach { state -> pictures.load(state.rows.mapNotNull { it.leaderPictureUrl }) }
        .collect { send(it) }
  }
      // The repositories' flows throw if the backend stops a listener
      .catch {
        Log.w(TAG, "Listening to the chats of $venueId failed", it)
        emit(VenueMessagesUiState(status = ChatStatus.FAILED))
      }

  /**
   * What was heard of the chats, the parties of their reservations, and the venue's reservations.
   */
  private class Heard(
      val chats: List<ReservationChatSummary>,
      val parties: Map<String, List<PartyMember>>,
      val reservations: List<Reservation>,
  ) {
    /** Whether the parties and [profiles] are those of [chats], not those from before a change. */
    fun isConsistentWith(profiles: Map<String, User?>): Boolean =
        parties.keys.containsAll(chats.map { it.reservationId }) &&
            profiles.keys.containsAll(leaderUidsOf(parties, reservations))

    /** The loaded list as of [time], without the chats closed by then. */
    fun toUiState(
        venueId: String,
        quests: List<Quest>,
        profiles: Map<String, User?>,
        pictures: Map<String, ImageBitmap>,
        time: Long,
    ): VenueMessagesUiState {
      val reservationsById = reservations.associateBy { it.id }
      val questsById = quests.associateBy { it.id }
      return VenueMessagesUiState(
          status = ChatStatus.LOADED,
          rows =
              chats
                  .filter { it.isOpenAt(time) }
                  .map { chat ->
                    val reservation = reservationsById[chat.reservationId]
                    val leader = reservation?.let { profiles[leaderUidOf(it, parties)] }
                    VenueMessageRow(
                        reservationId = chat.reservationId,
                        leaderName =
                            leader?.displayName?.takeIf { it.isNotBlank() }
                                ?: reservation?.explorerName?.takeIf { it.isNotBlank() },
                        leaderPictureUrl = leader?.pictureUrl,
                        leaderPicture = leader?.pictureUrl?.let(pictures::get),
                        questTitle = reservation?.let { questsById[it.questId]?.title },
                        lastMessage = chat.lastMessageText,
                        lastMessageByVenue = chat.lastSenderUid == venueId,
                        lastMessageAt = chat.lastMessageAt,
                    )
                  },
          now = time,
      )
    }
  }

  companion object {
    private const val TAG = "VenueMessagesViewModel"

    /** How long the listeners outlive the screen, so a quick rotation doesn't restart them. */
    private const val STOP_TIMEOUT_MS = 5_000L

    /** Builds the ViewModel of the signed-in venue's chats on the app's repositories. */
    fun factory(): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        VenueMessagesViewModel(
            AuthRepositoryProvider.repository,
            ReservationChatRepositoryProvider.repository,
            ReservationRepositoryProvider.repository,
            QuestRepositoryProvider.repository,
            PartyRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
        )
      }
    }
  }
}

/** The uid of who made [reservation], the first of its joined members in [parties], if any. */
private fun leaderUidOf(reservation: Reservation, parties: Map<String, List<PartyMember>>) =
    parties[reservation.id].orEmpty().creatorFirst(reservation).firstOrNull()?.uid

/** The uids of the leaders of [reservations], whose profiles name the rows. */
private fun leaderUidsOf(
    parties: Map<String, List<PartyMember>>,
    reservations: List<Reservation>,
): Set<String> = reservations.mapNotNullTo(HashSet()) { leaderUidOf(it, parties) }

/**
 * One open chat in the venue's Messages, as the S9 frames (#865) show it: the chat of the
 * reservation [reservationId], with its party's leader, [leaderName] (null while unknown) and
 * picture, which is at [leaderPictureUrl] and shows as [leaderPicture] once downloaded: null while
 * missing or not downloaded, when their initials show instead. Then the title of the reserved
 * quest, null if it was deleted or can't be read, and the newest message, [lastMessage], sent at
 * [lastMessageAt] (epoch milliseconds), by the venue if [lastMessageByVenue].
 */
data class VenueMessageRow(
    val reservationId: String,
    val leaderName: String?,
    val leaderPictureUrl: String?,
    val leaderPicture: ImageBitmap?,
    val questTitle: String?,
    val lastMessage: String,
    val lastMessageByVenue: Boolean,
    val lastMessageAt: Long,
)

/**
 * The venue's open chats, newest message first, as of [now] (epoch milliseconds): the times on the
 * rows count from it, and a chat closed by then has left [rows].
 */
data class VenueMessagesUiState(
    val status: ChatStatus = ChatStatus.LOADING,
    val rows: List<VenueMessageRow> = emptyList(),
    val now: Long = 0L,
)
