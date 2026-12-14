// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.isOpenAt
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.common.distanceTo
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.observeProfiles
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel.Companion.NEARBY_RADIUS_METERS
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.picture.EXPLORER_PICTURE_EDGE_PX
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the search for explorers around the user stands. */
enum class ExplorersStatus {
  /** The user's position is being looked up, or the location permission isn't answered yet. */
  LOCATING,
  /** The user's position is unknown: the permission was refused, or no fix came. */
  NO_LOCATION,
  /** The explorers around the user are loading. */
  LOADING,
  /** [NearbyExplorersUiState.explorers] holds the explorers around the user, maybe none. */
  LOADED,
  /**
   * The explorers failed to load, until [NearbyExplorersViewModel.onRetry] loads them again. If
   * [NearbyExplorersUiState.offline], "Try again" can't help: they load again once back online.
   */
  FAILED,
}

/**
 * What the map's Explorers mode shows, as its pins (E50.5) and its list (E50.6).
 *
 * @property status Where the search stands. Only [ExplorersStatus.LOADED] has [explorers].
 * @property explorers The explorers available within [NEARBY_RADIUS_METERS] of the user who pass
 *   [filters], nearest first, without the user themself.
 * @property offline Whether the device is offline. [explorers] are then the ones last heard of, who
 *   may have left or hidden since, so the screen says so, and starting a chat, which needs a
 *   connection, is disabled.
 * @property filters The filters the user picked.
 * @property startingChat Whether a chat is being started, so "Start chat" can wait for it.
 * @property startChatFailedFor The uid of the explorer whose chat could not be started, until the
 *   user tries again or [NearbyExplorersViewModel.clearChatStart]; `null` if none failed.
 */
data class NearbyExplorersUiState(
    val status: ExplorersStatus = ExplorersStatus.LOCATING,
    val explorers: List<NearbyExplorer> = emptyList(),
    val offline: Boolean = false,
    val filters: ExplorerFilters = ExplorerFilters(),
    val startingChat: Boolean = false,
    val startChatFailedFor: String? = null,
) {
  /**
   * Whether the map says the explorers failed to load, with a "Try again". Not offline: the offline
   * banner says why, and the explorers load again by themselves once back online.
   */
  val showsLoadError: Boolean
    get() = status == ExplorersStatus.FAILED && !offline
}

/**
 * Holds the explorers the user [explorerUid] can meet around them, for the map's Explorers mode.
 *
 * Once located, it lists the visible explorers within [NEARBY_RADIUS_METERS] who pass the
 * [ExplorerFilters] picked, named by their profiles, and drops each when their time runs out by
 * [clock], before the repository deletes them, catching up on [onResume] after the phone slept. The
 * position is looked up again when the map comes back, the mode is shown or the list opened, and
 * the list restarts only past [MOVED_METERS]. Offline it keeps the explorers last heard of; back
 * online, a failed listing loads again without [onRetry]. [startChat] opens one chat at a time and
 * announces it on [chatStarted]. While the mode is shown, the listed explorers' pictures download
 * into [pictures], each once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NearbyExplorersViewModel(
    private val explorerUid: String,
    private val locationRepository: LocationRepository,
    private val presenceRepository: PresenceRepository,
    private val userRepository: UserRepository,
    connectivityRepository: ConnectivityRepository,
    private val chatRepository: DirectChatRepository,
    pictureRepository: UserPictureRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    decodePicture: suspend (ByteArray) -> ImageBitmap? = {
      decodeAvatar(it, EXPLORER_PICTURE_EDGE_PX)
    },
) : ViewModel() {
  private val position = MutableStateFlow<Position>(Position.Locating)
  /** Each new value listens to the explorers again (see [onRetry]). */
  private val attempts = MutableStateFlow(0)
  /** How many times the map resumed: each new value reads the clock again (see [onResume]). */
  private val resumes = MutableStateFlow(0)
  private val filters = MutableStateFlow(ExplorerFilters())
  private var lookup: Job? = null

  /** Whether a lookup of the user's position is under way. */
  private val locating
    get() = lookup?.isActive == true

  private var chatStart: Job? = null
  private val chat = MutableStateFlow(ChatStart())
  private val startedChats = MutableSharedFlow<String>(extraBufferCapacity = 1)
  private val shown = MutableStateFlow(false)
  private val loader = ProfilePictures(viewModelScope, pictureRepository, decodePicture)

  /** The explorers' pictures downloaded so far, by url. What was loaded stays when hidden. */
  val pictures: StateFlow<Map<String, ImageBitmap>> = loader.pictures

  /**
   * The ids of the chats [startChat] opens, each announced once, to whoever listens when it opens.
   * A chat opened while nobody listens is not kept for later, so a stale one never opens a screen.
   */
  val chatStarted: SharedFlow<String> = startedChats.asSharedFlow()

  private val offline =
      connectivityRepository
          .observeOffline(TAG)
          .stateIn(viewModelScope, SharingStarted.Eagerly, false)

  /** The search, without the connection. */
  private val search: StateFlow<NearbyExplorersUiState> =
      combine(position, attempts) { at, _ -> at }
          .flatMapLatest { at ->
            when (at) {
              Position.Locating -> flowOf(NearbyExplorersUiState(ExplorersStatus.LOCATING))
              Position.Unknown -> flowOf(NearbyExplorersUiState(ExplorersStatus.NO_LOCATION))
              is Position.Known -> explorersAround(at.location)
            }
          }
          .stateIn(viewModelScope, SharingStarted.Eagerly, NearbyExplorersUiState())

  /**
   * How many chats the explorer has open, for the map's chat button. Reads the chat documents only,
   * not their messages, and counts again when the next one closes.
   */
  val openChatCount: StateFlow<Int> =
  // Asked for only once the button listens, so building the ViewModel queries nothing
  flow {
    emitAll(chatRepository.observeOpenChatsOf(explorerUid))
  }
      .transformLatest { found ->
        val chats = found.filter { explorerUid in it.memberUids }
        while (true) {
          val now = clock()
          emit(chats.count { it.isOpenAt(now) })
          val next = chats.map { it.closesAt }.filter { it > now }.minOrNull() ?: break
          delay(next - now)
        }
      }
      .catch {
        Log.w(TAG, "Counting the open chats failed", it)
        emit(0)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

  /** What the Explorers mode shows now; the map observes it. */
  val uiState: StateFlow<NearbyExplorersUiState> =
      combine(search, filters, offline, chat, resumes) { found, chosen, isOffline, starting, _ ->
            found.copy(
                offline = isOffline,
                filters = chosen,
                startingChat = starting.inFlight,
                startChatFailedFor = starting.failedFor,
            )
          }
          .transformLatest { found ->
            // Filters again when someone's time left gets too short for them
            while (true) {
              val now = clock()
              val passing = found.explorers.filter { found.filters.matches(it, now) }
              emit(found.copy(explorers = passing))
              val next = found.filters.nextChange(found.explorers, now) ?: break
              delay(next - now)
            }
          }
          .stateIn(viewModelScope, SharingStarted.Eagerly, NearbyExplorersUiState())

  init {
    // Back online, a failed listing loads again. Not on the first value: a failure while online
    // keeps its "Try again"
    viewModelScope.launch {
      offline.drop(1).collect { isOffline ->
        if (!isOffline && search.value.status == ExplorersStatus.FAILED) attempts.update { it + 1 }
      }
    }
    // Only the explorers on screen need their pictures: nothing is downloaded in Quests mode
    viewModelScope.launch {
      combine(uiState, shown) { state, isShown -> if (isShown) state.explorers else emptyList() }
          .collect { explorers -> loader.load(explorers.mapNotNull { it.pictureUrl }) }
    }
  }

  /**
   * Called with whether the Explorers mode is shown, so the explorers' pictures load only then.
   * Showing it looks for the position again, as the user may have moved since.
   */
  fun onExplorersShown(isShown: Boolean) {
    shown.value = isShown
    if (isShown) relocate()
  }

  /** Called when the user opens the list of explorers; looks for the position again. */
  fun onListOpened() {
    relocate()
  }

  /**
   * Called with the answer to the location permission request, or with `true` when it was already
   * granted, which the map does each time it comes back. Locates the user, or once they are
   * located, looks for their position again.
   */
  fun onLocationPermissionResult(granted: Boolean) {
    if (!granted) {
      lookup?.cancel()
      position.value = Position.Unknown
    } else if (position.value !is Position.Known && !locating) {
      locate()
    } else {
      relocate()
    }
  }

  /**
   * Called each time the map resumes. The waits that drop an explorer once their time runs out, or
   * gets shorter than [ExplorerFilters.freeFor], don't count while the phone sleeps, so the
   * explorers are worked out again from [clock] now, rather than once the rest of those waits runs
   * out.
   */
  fun onResume() {
    resumes.update { it + 1 }
  }

  /** Lists only the explorers who pass [chosen]. */
  fun onFiltersChange(chosen: ExplorerFilters) {
    filters.value = chosen
  }

  /**
   * Looks for the user's position again if it is unknown, or else listens to the explorers again.
   */
  fun onRetry() {
    if (position.value == Position.Unknown) locate() else attempts.update { it + 1 }
  }

  /**
   * Starts a chat with the explorer [uid], and announces it on [chatStarted] once it is open. Does
   * nothing while another start is waiting, so a second tap doesn't open two.
   */
  fun startChat(uid: String) {
    if (chatStart?.isActive == true) return
    chat.value = ChatStart(inFlight = true)
    chatStart = viewModelScope.launch {
      chatRepository
          .startChat(explorerUid, uid)
          .onSuccess {
            chat.value = ChatStart()
            startedChats.tryEmit(it)
          }
          .onFailure {
            // Our own cancel ends the job here; one the repository reports itself is a failure
            if (it is CancellationException) ensureActive()
            Log.w(TAG, "Starting a chat with $uid failed", it)
            chat.value = ChatStart(failedFor = uid)
          }
    }
  }

  /**
   * Forgets the chat start: a start still waiting is cancelled and never announced, and a failure
   * is no longer reported. Called when the user turns to something else.
   */
  fun clearChatStart() {
    chatStart?.cancel()
    chatStart = null
    chat.value = ChatStart()
  }

  /**
   * Looks for the position of a user already located, keeping the explorers listed meanwhile. They
   * are listed again from the new position only if it is more than [MOVED_METERS] from the one they
   * were listed from, so a phone that hasn't moved doesn't restart the listing. A lookup that finds
   * no position keeps the last one.
   */
  private fun relocate() {
    val from = (position.value as? Position.Known)?.location ?: return
    if (locating) return
    lookup = viewModelScope.launch {
      val now = locationRepository.currentLocation() ?: return@launch
      if (now.distanceTo(from) > MOVED_METERS) position.value = Position.Known(now)
    }
  }

  private fun locate() {
    lookup = viewModelScope.launch {
      position.value = Position.Locating
      position.value =
          locationRepository.currentLocation()?.let { Position.Known(it) } ?: Position.Unknown
    }
  }

  // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
  private fun explorersAround(from: Location): Flow<NearbyExplorersUiState> =
      presenceRepository
          .observeNearby(from.boundsWithin(NEARBY_RADIUS_METERS), clock())
          .map { presences -> presences.filter { it.uid != explorerUid } }
          .flatMapLatest { others ->
            userRepository.observeProfiles(others.map { it.uid }).map { others to it }
          }
          // Restarts the wait below on each resume, without listening to the explorers again
          .combine(resumes) { listed, _ -> listed }
          .transformLatest { (others, profiles) ->
            // Lists them again each time someone's time runs out, so they leave the list on time
            while (true) {
              val now = clock()
              val explorers = nearbyExplorers(others, profiles, explorerUid, from, now)
              emit(NearbyExplorersUiState(ExplorersStatus.LOADED, explorers))
              val next = others.map { it.availableUntil }.filter { it > now }.minOrNull() ?: break
              delay(next - now)
            }
          }
          .onStart { emit(NearbyExplorersUiState(ExplorersStatus.LOADING)) }
          .catch { // NOSONAR
            Log.w(TAG, "Listening to the explorers around the user failed", it)
            emit(NearbyExplorersUiState(ExplorersStatus.FAILED))
          }

  /** Where starting a chat stands. */
  private data class ChatStart(val inFlight: Boolean = false, val failedFor: String? = null)

  /** The user's position, as far as the view model knows it. */
  private sealed interface Position {
    data object Locating : Position

    data object Unknown : Position

    data class Known(val location: Location) : Position
  }

  companion object {
    private const val TAG = "NearbyExplorersVM"
    private const val STOP_TIMEOUT_MS = 5_000L

    /** How far the user moves before the explorers are listed again from their new position. */
    internal const val MOVED_METERS = 100.0

    /** Builds the ViewModel of the explorer [explorerUid] on the app's repositories. */
    fun factory(explorerUid: String): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        NearbyExplorersViewModel(
            explorerUid,
            LocationRepositoryProvider.repository(app()),
            PresenceRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            ConnectivityRepositoryProvider.repository(app()),
            DirectChatRepositoryProvider.repository,
            UserPictureRepositoryProvider.repository(app()),
        )
      }
    }

    private fun CreationExtras.app() = this[APPLICATION_KEY]!!
  }
}
