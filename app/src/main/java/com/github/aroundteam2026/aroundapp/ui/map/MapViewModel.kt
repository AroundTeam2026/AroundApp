// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.common.contains
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.nextExpiryAfter
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the map shows.
 *
 * @property areaToFrame The area the camera must move to, or null once the map framed it.
 * @property showsUserLocation Whether to draw the explorer's position, which needs the permission.
 * @property locationRefused Whether the explorer refused the location permission, so the map says
 *   it is off. False until they answer.
 * @property positionKnown Whether the explorer's position is known, so [nearby] is closest first
 *   with distances. False without the permission, until the first fix, and while the phone's
 *   location is off, even with the permission.
 * @property locateFailed Whether Locate was tapped but no position was found, e.g. with the phone's
 *   location off. The screen says so once, then calls [MapViewModel.onLocateFailedShown].
 * @property pins The venues to mark: those on screen with a valid quest that passes [filters], and
 *   the open one wherever it is and whatever its quests. Each features its first quest that passes
 *   them, so its card shows what the explorer filtered for.
 * @property selectedPinKey The [VenuePin.key] of the pin whose card is open, or null when every pin
 *   is closed.
 * @property nearby The valid quests for the list: those within [MapViewModel.NEARBY_RADIUS_METERS]
 *   of the explorer, nearest first, or, while their position is unknown, every valid quest by venue
 *   name, with no distance. Only those that pass [filters] are listed.
 * @property filters The filters the explorer chose for the list. They also hide the pins without a
 *   matching quest, except the open one, so its card doesn't vanish while read.
 * @property showsNearby Whether the nearby quests are open over the map. They and a card are never
 *   open together.
 * @property loadFailed Whether the quests or their venues failed to load, so the map has no pins
 *   even where there are quests. False again once they load, and always false offline, as the map
 *   then shows what Firestore kept on the phone and loads the rest once back online.
 * @property retrying Whether what failed is being listened to again after [MapViewModel.onRetry],
 *   until it answers.
 */
data class MapUiState(
    val areaToFrame: GeoBounds?,
    val showsUserLocation: Boolean = false,
    val locationRefused: Boolean = false,
    val positionKnown: Boolean = false,
    val locateFailed: Boolean = false,
    val pins: List<VenuePin> = emptyList(),
    val selectedPinKey: String? = null,
    val nearby: List<NearbyQuest> = emptyList(),
    val showsNearby: Boolean = false,
    val filters: NearbyFilters = NearbyFilters(),
    val loadFailed: Boolean = false,
    val retrying: Boolean = false,
)

/**
 * Holds the map's state: the pins of the venues on screen with valid quests, at most one open into
 * its card, and the valid quests near the explorer, built from the same data.
 *
 * The map starts on [DEFAULT_MAP_CENTER], then frames [NEARBY_RADIUS_METERS] around the explorer
 * once located. Pins follow quests, venues and rewards expiring by [clock], catching up on
 * [onResume] after the phone slept. A failed load shows until [onRetry], except offline: the map
 * keeps what it had, and back online reloads what failed by itself, saying it failed only if that
 * reload fails or doesn't answer within [RELOAD_TIMEOUT_MILLIS].
 *
 * Each venue's picture downloads through [pictureRepository], decoded by [decodePicture]; until it
 * arrives, or without a repository, its pin shows the quest flag and its card its initials.
 */
class MapViewModel(
    private val locationRepository: LocationRepository,
    private val questRepository: QuestRepository,
    private val venueRepository: VenueRepository,
    connectivityRepository: ConnectivityRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    pictureRepository: UserPictureRepository? = null,
    decodePicture: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  private val _uiState =
      MutableStateFlow(
          MapUiState(areaToFrame = DEFAULT_MAP_CENTER.boundsWithin(NEARBY_RADIUS_METERS))
      )
  /** What the map shows now; the screen observes it. */
  val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

  private var lookup: Job? = null
  private var located = false
  /**
   * Whether the explorer picked a venue, which the first framing of their position must not undo.
   */
  private var picked = false

  /** Whether the explorer tapped Locate since the last lookup ended. */
  private var locateTapped = false

  /** The part of the world on screen, or null until the map reports it. */
  private val visibleArea = MutableStateFlow<GeoBounds?>(null)
  /** Where the explorer was located, which pins measure their distance from; null until then. */
  private val explorer = MutableStateFlow<Location?>(null)
  /** The [VenuePin.key] of the pin whose card the explorer opened, or null. */
  private val selectedPinKey = MutableStateFlow<String?>(null)
  /** The filters of the nearby list and the pins. */
  private val filters = MutableStateFlow(NearbyFilters())
  /** The quests' attempt: each new value listens to them again (see [reload]). */
  private val questAttempts = MutableStateFlow(0)
  /** The venues' attempt: each new value listens to them again (see [reload]). */
  private val venueAttempts = MutableStateFlow(0)
  /** How many times the map resumed: each new value reads the clock again (see [onResume]). */
  private val resumes = MutableStateFlow(0)
  /**
   * The last reload asked of each listener. It waits until [content] holds that attempt's answer,
   * which arrives with the answer itself, so the screen never sees one without the other.
   */
  private val reloads = MutableStateFlow<Map<Listener, Reload>>(emptyMap())
  /**
   * Ends the wait for the reloads asked when the device came back online; see [reloadWhatFailed].
   */
  private var reloadTimeout: Job? = null
  /**
   * Whether the device is online, assumed until the repository says otherwise. As for the other
   * screens, a disconnect counts once it lasted a moment, and a failure to watch it counts as
   * online. Declared before [content], whose listeners read it as soon as they start.
   */
  private val online =
      connectivityRepository
          .observeOffline(TAG)
          .map { offline -> !offline }
          .stateIn(viewModelScope, SharingStarted.Eagerly, true)
  /** The venues' pictures, each downloaded once; declared before [content], which loads them. */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decodePicture)
  /**
   * The pins of every venue with valid quests, on screen or not, and the nearby list, built
   * together from each snapshot of [mapData], so the screen never shows one newer than the other.
   * Each snapshot loads its venues' pictures, trying a failed one again, and each picture that
   * arrives shows on its venue's pin, card and nearby quests.
   */
  private val content =
      mapData()
          // Every venue the map knows, on screen or not: few enough for now. With many more, load
          // only the pins on screen
          .onEach { data -> pictures.load(data.venues.value.values.mapNotNull { it.pictureUrl }) }
          .combine(pictures.pictures) { data, loaded ->
            val iconOf = { venue: Venue? -> venuePicture(venue, loaded) ?: VenueAvatar.QuestFlag }
            val avatarOf = { venue: Venue?, name: String ->
              venuePicture(venue, loaded) ?: INITIALS_AVATAR(venue, name)
            }
            val quests = data.quests.value
            val venues = data.venues.value
            MapContent(
                pins = buildVenuePins(quests, venues, data.now, data.here, iconOf, avatarOf),
                nearby = nearbyQuests(quests, venues, data.now, data.here, avatarOf = avatarOf),
                positionKnown = data.here != null,
                questsFailed = data.quests.failed,
                venuesFailed = data.venues.failed,
                questsAttempt = data.quests.attempt,
                venuesAttempt = data.venues.attempt,
            )
          }
          .stateIn(viewModelScope, SharingStarted.Eagerly, MapContent(emptyList(), emptyList()))

  init {
    viewModelScope.launch {
      // The venues on screen with a quest that passes the filters get a pin featuring it, and the
      // open one keeps its pin wherever it is and whatever its quests: the card is far bigger than
      // the pin, so it can still be on screen when its venue isn't, and it mustn't vanish while the
      // explorer reads it
      combine(content, visibleArea, selectedPinKey, filters, combine(reloads, online, ::Pair)) {
              current,
              area,
              opened,
              chosen,
              (asked, isOnline) ->
            val selected = opened?.takeIf { id -> current.pins.any { it.key == id } }
            val shown =
                current.pins.mapNotNull { pin ->
                  val match = chosen.firstMatch(pin)
                  val onScreen = area != null && pin.location in area
                  when {
                    match != null && (onScreen || pin.key == selected) ->
                        pin.copy(featuredQuest = match)
                    pin.key == selected -> pin
                    else -> null
                  }
                }
            val listed = current.nearby.filter(chosen::matches)
            val waiting = current.awaiting(asked)
            // One error for both: without quests there are no venues to load either. Offline,
            // "Try again" couldn't help: the offline banner shows instead. Back online, it waits
            // for what was loaded again, which needed no tap
            val failed = current.failed && isOnline && waiting.all { it.tapped }
            ShownMap(
                shown,
                opened,
                selected,
                listed,
                current.positionKnown,
                chosen,
                failed,
                waiting.any { it.tapped },
            )
          }
          .collect { (shown, opened, selected, nearby, positionKnown, chosen, failed, retrying) ->
            // A venue left without valid quests closes its card for good
            if (selected == null && opened != null) selectedPinKey.compareAndSet(opened, null)
            // One update, so the pins and the list always come from the same snapshot
            _uiState.update {
              it.copy(
                  pins = shown,
                  selectedPinKey = selected,
                  nearby = nearby,
                  positionKnown = positionKnown,
                  filters = chosen,
                  loadFailed = failed,
                  retrying = retrying,
              )
            }
          }
    }
    // Back online, whatever failed loads again, so the explorer needn't try again themselves. Not
    // on the first value: a failure while online keeps its "Try again"
    viewModelScope.launch { online.drop(1).collect { if (it) reloadWhatFailed() } }
  }

  /**
   * Called with the answer to the location permission request, or with `true` when it was already
   * granted. The explorer is located once per visit to the map: switching back to the Map tab keeps
   * the camera where they left it, unless no position was found yet. Once found, the camera frames
   * it, unless the explorer already picked a venue, which stays in view.
   */
  fun onLocationPermissionResult(granted: Boolean) {
    _uiState.update { it.copy(showsUserLocation = granted, locationRefused = !granted) }
    if (granted && !located) locate()
  }

  /**
   * Called when the explorer taps Locate: finds them again and frames their position as when the
   * map opened, leaving the venue they picked. A venue picked while they are located stays in view.
   * If no position is found, [MapUiState.locateFailed] says so.
   */
  fun onLocate() {
    picked = false
    locateTapped = true
    locate()
  }

  /** Called once the map has told the explorer about [MapUiState.locateFailed]. */
  fun onLocateFailedShown() {
    _uiState.update { it.copy(locateFailed = false) }
  }

  /** Locates the explorer, unless a lookup is already running, and frames them. */
  private fun locate() {
    if (lookup?.isActive == true) return
    lookup = viewModelScope.launch {
      val here = locationRepository.currentLocation()
      val tapped = locateTapped
      locateTapped = false
      if (here == null) {
        // Only a tap asks for an answer: the lookup as the map opens fails quietly
        if (tapped) _uiState.update { it.copy(locateFailed = true) }
        return@launch
      }
      located = true
      explorer.value = here
      // A venue picked meanwhile stays in view: its card would be left off screen
      if (!picked)
          _uiState.update { it.copy(areaToFrame = here.boundsWithin(NEARBY_RADIUS_METERS)) }
    }
  }

  /**
   * Called once the camera shows [area]. A newer area that arrived while the camera moved is kept,
   * so it still gets framed.
   */
  fun onAreaFramed(area: GeoBounds) {
    _uiState.update { it.copy(areaToFrame = it.areaToFrame.afterFraming(area)) }
  }

  /** Called with the part of the world on screen, each time the camera stops moving. */
  fun onVisibleAreaChanged(area: GeoBounds) {
    visibleArea.value = area
  }

  /**
   * Called when the explorer taps the closed pin [key] (see [VenuePin.key]): opens its card,
   * closing any other. A tap on a pin that no longer has valid quests changes nothing.
   */
  fun onPinClick(key: String) {
    if (content.value.pins.none { it.key == key }) return
    picked = true
    selectedPinKey.value = key
    // The card must stay in sight
    _uiState.update { it.copy(showsNearby = false) }
  }

  /** Called when the explorer taps the map itself: closes the open card, not the nearby quests. */
  fun onMapClick() {
    selectedPinKey.value = null
  }

  /** Called when the explorer opens the nearby quests: shows them, closing the open card. */
  fun onNearbyOpen() {
    selectedPinKey.value = null
    _uiState.update { it.copy(showsNearby = true) }
  }

  /** Called when the explorer changes the nearby list's filters; they stay until changed again. */
  fun onFiltersChange(filters: NearbyFilters) {
    this.filters.value = filters
  }

  /**
   * Called when the explorer taps "Try again" after the quests or their venues failed to load:
   * listens again to the quests if they failed, otherwise to the venues. Does nothing while nothing
   * failed or a retry waits for its answer, as each new listener costs Firestore reads.
   */
  fun onRetry() {
    val current = content.value
    if (!current.failed || current.awaiting(reloads.value).isNotEmpty()) return
    reload(if (current.questsFailed) Listener.QUESTS else Listener.VENUES, tapped = true)
  }

  /**
   * Listens again to every listener that failed, the quests and the venues alike: the venues kept
   * offline wouldn't change, so reloading the quests alone wouldn't reload them. Their failure
   * stays hidden until they answer, or for [RELOAD_TIMEOUT_MILLIS] at most, after which the
   * explorer can try again themselves.
   */
  private fun reloadWhatFailed() {
    val current = content.value
    if (!current.failed) return
    if (current.questsFailed) reload(Listener.QUESTS, tapped = false)
    if (current.venuesFailed) reload(Listener.VENUES, tapped = false)
    reloadTimeout?.cancel()
    reloadTimeout = viewModelScope.launch {
      delay(RELOAD_TIMEOUT_MILLIS)
      reloads.update { asked -> asked.filterValues { it.tapped } }
    }
  }

  /**
   * Listens again to [listener] with a new attempt, which the screen waits for; [tapped] when the
   * explorer asked for it with "Try again".
   */
  private fun reload(listener: Listener, tapped: Boolean) {
    val attempts = if (listener == Listener.QUESTS) questAttempts else venueAttempts
    val attempt = attempts.value + 1
    reloads.update { it + (listener to Reload(attempt, tapped)) }
    attempts.value = attempt
  }

  /**
   * Called each time the map resumes. The wait for the next reward to expire doesn't count while
   * the phone sleeps, so the rewards that expired meanwhile are dropped now rather than once the
   * rest of that wait runs out.
   */
  fun onResume() {
    resumes.value++
  }

  /** Called when the explorer closes the nearby quests. */
  fun onNearbyClose() {
    _uiState.update { it.copy(showsNearby = false) }
  }

  /**
   * Called when the explorer taps the pin under [quest] in the nearby quests: opens its pin's card
   * in their place, as a tap on its pin does, and frames [VENUE_FRAME_RADIUS_METERS] around the
   * pin: the quest's own, or else its venue's. A page whose venue no longer has valid quests
   * changes nothing.
   */
  fun onShowOnMap(quest: NearbyQuest) {
    val pins = content.value.pins
    val pin =
        pins.find { it.key == quest.questId } ?: pins.find { it.key == quest.venueId } ?: return
    picked = true
    selectedPinKey.value = pin.key
    _uiState.update {
      it.copy(
          areaToFrame = pin.location.boundsWithin(VENUE_FRAME_RADIUS_METERS),
          showsNearby = false,
      )
    }
  }

  // NOSONAR below: Sonar's S1874 takes Flow.catch for deprecated code, but it isn't deprecated
  /**
   * The active quests, their venues, the explorer's position and the time: again on every change,
   * when a reward expires, once located and at each [onResume]. Without quests or venues there are
   * none, as each quest shows under its venue's name.
   *
   * A failed load is logged and reported in [Loaded.failed] until it loads, keeping what was last
   * loaded while offline (see [keptOffline]). The quests are listened to once for both the pins and
   * the list, and the venues again only when their set changes, as each listener costs Firestore
   * reads.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun mapData(): Flow<MapData> {
    val quests =
        questAttempts
            .flatMapLatest { attempt ->
              questRepository
                  .observeActiveQuests()
                  .map { Loaded(it, failed = false, attempt) }
                  .catch { // NOSONAR
                    Log.w(TAG, "Listening to the active quests failed", it)
                    emit(Loaded(emptyList(), failed = true, attempt))
                  }
            }
            .keptOffline()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(), replay = 1)
    val venues =
        quests
            .map { it.value.mapTo(mutableSetOf()) { quest -> quest.venueId } }
            .distinctUntilChanged()
            .combine(venueAttempts, ::Pair)
            .flatMapLatest { (venueIds, attempt) ->
              venueRepository
                  .observeVenues(venueIds)
                  .map { Loaded(it.associateBy { venue -> venue.id }, failed = false, attempt) }
                  .catch { // NOSONAR
                    Log.w(TAG, "Listening to venues $venueIds failed", it)
                    emit(Loaded(emptyMap(), failed = true, attempt))
                  }
            }
            .keptOffline()
    return combine(quests, venues, explorer, resumes) { current, known, here, _ ->
          Triple(current, known, here)
        }
        .transformLatest { (quests, venues, here) ->
          while (true) {
            val now = clock()
            emit(MapData(quests, venues, here, now))
            val nextExpiry = quests.value.nextExpiryAfter(now) ?: break
            delay(nextExpiry - now)
          }
        }
  }

  /**
   * Keeps the value last loaded when a listener fails while offline, still marked failed so it
   * loads again once back online; the map then keeps its pins rather than going empty.
   */
  private fun <T> Flow<Loaded<T>>.keptOffline(): Flow<Loaded<T>> = runningReduce { last, next ->
    if (next.failed && !online.value) next.copy(value = last.value) else next
  }

  /** What a listener answered on its [attempt]: its [value], empty when it [failed]. */
  private data class Loaded<T>(val value: T, val failed: Boolean, val attempt: Int)

  /** What the map knows at [now]: the active [quests], their [venues] by id, and the explorer. */
  private data class MapData(
      val quests: Loaded<List<Quest>>,
      val venues: Loaded<Map<String, Venue>>,
      val here: Location?,
      val now: Long,
  )

  /**
   * Every venue's pin and the nearby list, built from the same snapshot of [mapData], whether that
   * snapshot knew the explorer's position, whether the quests or the venues failed to load, and the
   * attempt of each that answered.
   */
  private data class MapContent(
      val pins: List<VenuePin>,
      val nearby: List<NearbyQuest>,
      val positionKnown: Boolean = false,
      val questsFailed: Boolean = false,
      val venuesFailed: Boolean = false,
      val questsAttempt: Int = 0,
      val venuesAttempt: Int = 0,
  ) {
    /** Whether the quests or their venues failed to load. */
    val failed: Boolean
      get() = questsFailed || venuesFailed

    /** The reloads in [asked] whose answer this content doesn't hold yet. */
    fun awaiting(asked: Map<Listener, Reload>): Collection<Reload> =
        asked
            .filter { (listener, reload) ->
              val answered = if (listener == Listener.QUESTS) questsAttempt else venuesAttempt
              answered < reload.attempt
            }
            .values
  }

  /**
   * What the screen shows: the [pins] on screen, the card the explorer [opened], the one still
   * [selected] (null once its venue has no valid quest left), the [nearby] list that passes the
   * [filters], whether the explorer's position is known ([positionKnown]), whether the quests or
   * their venues [failed] to load while online, and whether a retry is [retrying].
   */
  private data class ShownMap(
      val pins: List<VenuePin>,
      val opened: String?,
      val selected: String?,
      val nearby: List<NearbyQuest>,
      val positionKnown: Boolean,
      val filters: NearbyFilters,
      val failed: Boolean,
      val retrying: Boolean,
  )

  /**
   * A reload of a listener: the [attempt] it waits for, and whether the explorer [tapped] "Try
   * again" for it, which shows the error as retrying rather than hiding it.
   */
  private data class Reload(val attempt: Int, val tapped: Boolean)

  /** A listener that a retry, or coming back online, listens to again. */
  private enum class Listener {
    QUESTS,
    VENUES,
  }

  companion object {
    private const val TAG = "MapViewModel"

    /** The map frames this distance around the explorer, and lists the quests within it. */
    const val NEARBY_RADIUS_METERS = 5_000.0

    /** A tap on a nearby quest frames this distance around its venue, so 500 m across. */
    const val VENUE_FRAME_RADIUS_METERS = 250.0

    /**
     * How long a reload after coming back online may go unanswered before the map says loading
     * failed, so a network that never answers still ends on "Try again".
     */
    const val RELOAD_TIMEOUT_MILLIS = 10_000L

    /** Builds the [MapViewModel] with the app's repositories. */
    val factory: ViewModelProvider.Factory = viewModelFactory {
      initializer {
        val app = this[APPLICATION_KEY]!!
        MapViewModel(
            LocationRepositoryProvider.repository(app),
            QuestRepositoryProvider.repository,
            VenueRepositoryProvider.repository,
            ConnectivityRepositoryProvider.repository(app),
            pictureRepository = UserPictureRepositoryProvider.repository(app),
        )
      }
    }
  }
}
