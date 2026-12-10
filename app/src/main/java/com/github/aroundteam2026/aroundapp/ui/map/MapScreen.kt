// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings

/**
 * The Explorer's map, styled for light and dark mode without Google's place icons (see [mapStyle]),
 * framing [MapViewModel.NEARBY_RADIUS_METERS] around the explorer.
 *
 * It asks for the location permission if needed; while the location is off, a banner's "Turn on"
 * asks again or opens the settings, and while the venues fail to load, another's "Try again" loads
 * them again. Each venue on screen with valid quests gets a pin that opens into a card; the card
 * opens the venue's page and tapping the map closes it. A "Nearby quests" pill opens the nearby
 * quests over the map, closed by Back or by opening a card. Tapping a quest opens its details, its
 * pin frames its venue and opens its card, and filters narrow the list, not the pins. Pulled up,
 * the nearby quests stop under the banners, so the banners never cover their header.
 *
 * @param cameraPositionState Where the camera is; tests pass their own to read it.
 * @param onFocusQuest Opens the page of the venue with this id, scrolled to the quest with this id,
 *   which it picks without opening its details, when the quest's card is tapped.
 * @param onOpenQuest Opens the details of the quest with this id on its venue's page, when the
 *   quest is tapped in the nearby quests.
 * @param acceptViewModel Accepts the nearby quests from their "Accept quest"; without it, they
 *   offer none. It also says once, in a snackbar under the banners, that the server refused a
 *   booking the explorer hadn't been told about.
 * @param explorers Adds the Quests / Explorers switch under the banners: in Explorers mode the
 *   quests, their pins and the nearby quests are hidden, each explorer around has a pin that opens
 *   their profile sheet, and a note says when there are none. The mode survives rotation, and the
 *   quests come back as they were when switching back. Without it, the map only shows quests.
 *   "Start chat" on a sheet starts the chat through its view model, closes the sheet and then calls
 *   [MapExplorers.onChatStarted]; if it fails, the sheet stays open and says so.
 * @param mode The mode the map is in, which the caller may also set. Survives rotation by default.
 * @param showOfflineBanner Overlays the shared offline banner at the top of the map; by default,
 *   while the shell says the device is offline.
 */
@Composable
fun MapScreen(
    viewModel: MapViewModel = viewModel(factory = MapViewModel.factory),
    cameraPositionState: CameraPositionState = rememberMapCamera(),
    onFocusQuest: (venueId: String, questId: String) -> Unit,
    onOpenQuest: (venueId: String, questId: String) -> Unit,
    acceptViewModel: NearbyAcceptViewModel? = null,
    explorers: MapExplorers? = null,
    chats: MapChats? = null,
    mode: MutableState<MapMode> = rememberSaveable { mutableStateOf(MapMode.QUESTS) },
    showOfflineBanner: Boolean = LocalShowOfflineBanner.current,
) {
  val state by viewModel.uiState.collectAsState()
  // First, so the overlay's own Back, which lowers a pulled-up sheet, is registered after it and
  // asked first, even when the two enter the composition together
  var pickedExplorer by rememberSaveable { mutableStateOf<String?>(null) }
  var explorersListOpen by rememberSaveable { mutableStateOf(false) }
  val explorersMode = explorers != null && mode.value == MapMode.EXPLORERS
  val explorersState = explorers?.viewModel?.uiState?.collectAsState()?.value
  val aroundExplorers = explorersState?.explorers.orEmpty()
  // One set of pictures for the pins, the list and the profile sheet, loaded by the ViewModel
  val explorerPictures = explorers?.viewModel?.pictures?.collectAsState()?.value.orEmpty()
  if (explorers != null) {
    val onChatStarted by rememberUpdatedState(explorers.onChatStarted)
    // Leaving Explorers mode, however it happens, drops a chat still being started: it would open
    // a chat the explorer has turned away from. Leaving the map hides them too, so a ViewModel
    // that outlives it downloads no pictures off-screen
    DisposableEffect(explorersMode) {
      explorers.viewModel.onExplorersShown(explorersMode)
      if (!explorersMode) explorers.viewModel.clearChatStart()
      onDispose { explorers.viewModel.onExplorersShown(false) }
    }
    LaunchedEffect(explorers.viewModel) {
      explorers.viewModel.chatStarted.collect {
        pickedExplorer = null
        onChatStarted(it)
      }
    }
  }
  // The quests keep their state while hidden, so Back must not close them unseen
  BackHandler(enabled = state.showsNearby && !explorersMode, onBack = viewModel::onNearbyClose)
  BackHandler(enabled = explorersMode && explorersListOpen) { explorersListOpen = false }
  val acceptState = acceptViewModel?.uiState?.collectAsState()?.value
  val snackbarHostState = remember { SnackbarHostState() }
  val refusedNotice = stringResource(R.string.accept_quest_refused_notice)
  LaunchedEffect(acceptState?.refusalNotice) {
    if (acceptState?.refusalNotice == true) {
      snackbarHostState.showSnackbar(refusedNotice)
      // Only once it was shown through: leaving the map or rotating the phone cancels this effect
      // before, and the explorer is then told when the map is back
      acceptViewModel.onRefusalNoticeShown()
    }
  }
  val onLocationResult: (Boolean) -> Unit = { granted ->
    viewModel.onLocationPermissionResult(granted)
    explorers?.viewModel?.onLocationPermissionResult(granted)
  }
  RequestLocationPermission(onLocationResult)
  // Rewards that expired while the phone slept are dropped as soon as the map is back
  LifecycleResumeEffect(viewModel) {
    viewModel.onResume()
    onPauseOrDispose {}
  }
  val turnOnLocation = rememberTurnOnLocation(onLocationResult)
  val mapStyle = rememberMapStyle()
  val markerColors = MarkerDefaults.colors()
  val markerStyle = remember(markerColors) { MarkerDefaults.style(markerColors) }
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val markerHits =
      remember(markerStyle, density, direction) {
        QuestMarkerHitTest(markerStyle, density, direction)
      }
  val mapTaps = remember { MapTapPosition() }
  // The height of the banners' column, margins included, so the pulled-up nearby sheet stops under
  // it rather than covering its own header with two banners
  var bannersHeight by remember { mutableIntStateOf(0) }

  fun openMarker(pin: VenuePin) {
    if (pin.key == state.selectedPinKey) onFocusQuest(pin.venueId, pin.featuredQuest.id)
    else viewModel.onPinClick(pin.key)
  }

  fun onExplorersMapTap() {
    explorerAt(mapTaps.take(), aroundExplorers, density, cameraPositionState.projection)?.let {
      pickedExplorer = it.uid
    }
  }

  fun onMapTap(sdkMarker: VenuePin? = null) {
    val projection = cameraPositionState.projection
    val project = projection?.let { map ->
      { pin: VenuePin -> map.toScreenLocation(pin.location.toLatLng()) }
    }
    val hit = markerHits.find(mapTaps.take(), state.pins, state.selectedPinKey, sdkMarker, project)
    if (hit == null) viewModel.onMapClick() else openMarker(hit)
  }

  fun onAnyMapTap() = if (explorersMode) onExplorersMapTap() else onMapTap()

  BoxWithConstraints(Modifier.fillMaxSize().testTag(C.Tag.MAP_SCREEN)) {
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    GoogleMap(
        modifier = Modifier.fillMaxSize().testTag(C.Tag.MAP).observeMapTaps(mapTaps),
        cameraPositionState = cameraPositionState,
        // Both need the permission, or the Maps SDK throws a SecurityException
        properties =
            MapProperties(
                isMyLocationEnabled = state.showsUserLocation,
                mapStyleOptions = mapStyle,
            ),
        uiSettings = mapUiSettings(state.showsUserLocation),
        // Whatever the style leaves uncoloured follows the theme too, where the device's Maps
        // renderer has dark colours; it uses the light ones unless told otherwise
        mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
        onMapClick = { onAnyMapTap() },
        onPOIClick = { onAnyMapTap() },
    ) {
      FrameArea(state.areaToFrame, cameraPositionState, width, height, viewModel::onAreaFramed)
      ReportVisibleArea(
          cameraPositionState,
          IntSize(width, height),
          viewModel::onVisibleAreaChanged,
      )
      if (explorers != null && explorersMode) {
        ExplorerMarkers(
            aroundExplorers,
            explorerPictures,
            onMarkerClick = { pickedExplorer = it.uid },
        )
      } else {
        QuestMarkers(
            pins = state.pins,
            selectedPinKey = state.selectedPinKey,
            style = markerStyle,
            onMarkerClick = ::onMapTap,
            onCardSize = markerHits::recordCardSize,
        )
      }
    }
    if (explorers != null && explorersMode) {
      ExplorersOverlay(
          explorersState ?: NearbyExplorersUiState(),
          pickedExplorer,
          explorers.viewModel::startChat,
          onDismiss = {
            pickedExplorer = null
            explorers.viewModel.clearChatStart()
          },
          listOpen = explorersListOpen,
          onListOpenChange = {
            explorersListOpen = it
            if (it) explorers.viewModel.onListOpened()
          },
          onFiltersChange = explorers.viewModel::onFiltersChange,
          onPick = { pickedExplorer = it.uid },
          onRetry = explorers.viewModel::onRetry,
          pulledUpTop = maxOf(PULLED_UP_TOP, with(density) { bannersHeight.toDp() }),
          explorerPictures = explorerPictures,
      )
    } else if (state.showsNearby) {
      NearbyQuestOverlay(
          state.nearby,
          locationOn = state.showsUserLocation,
          // The quests stay open, so Back from the details finds them where they were
          onOpenQuest = { onOpenQuest(it.venueId, it.questId) },
          onShowOnMap = viewModel::onShowOnMap,
          onClose = viewModel::onNearbyClose,
          filters = state.filters,
          onFiltersChange = viewModel::onFiltersChange,
          pulledUpTop = maxOf(PULLED_UP_TOP, with(density) { bannersHeight.toDp() }),
          acceptState = acceptState,
          onAccept = { acceptViewModel?.accept(it) },
      )
    } else {
      NearbyButton(
          viewModel::onNearbyOpen,
          Modifier.align(Alignment.BottomEnd).padding(AroundSpacing.Large),
      )
    }
    // The location banner comes last, under the offline or failure one, which says why pins may be
    // missing. Drawn after the nearby quests, so the banners stay visible and usable over the dim
    Column(
        Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .onSizeChanged { bannersHeight = it.height }
            .padding(AroundSpacing.Large),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
    ) {
      if (showOfflineBanner) OfflineBanner()
      if (state.loadFailed) VenuesErrorBanner(viewModel::onRetry, retrying = state.retrying)
      if (state.locationRefused) LocationBanner(turnOnLocation)
      TopControls(mode.takeIf { explorers != null }, chats, state.showsUserLocation)
      SnackbarHost(snackbarHostState)
    }
  }
}

/**
 * The map's own buttons: the my-location one only with [showsUserLocation], which needs the
 * permission, and no zoom buttons, which would sit under the "Nearby quests" pill. Pinching and
 * double-tapping still zoom.
 */
internal fun mapUiSettings(showsUserLocation: Boolean) =
    MapUiSettings(myLocationButtonEnabled = showsUserLocation, zoomControlsEnabled = false)

/** Room for Google's my-location button, as wide as it is, and the gap the frames leave. */
private val LOCATE_ROOM = 48.dp

/**
 * The row under the banners: the Quests / Explorers switch when [mode] is given, and the chat
 * button of [chats] at the end (#736), left of Google's my-location button while it [locates].
 */
@Composable
private fun TopControls(mode: MutableState<MapMode>?, chats: MapChats?, locates: Boolean) {
  if (mode == null && chats == null) return
  Row(verticalAlignment = Alignment.CenterVertically) {
    mode?.let { MapModeSwitch(it.value, onModeChange = { picked -> it.value = picked }) }
    Spacer(Modifier.weight(1f))
    chats?.let { ChatsButton(it) }
    // Google draws its my-location button in the top end corner, which the FF.1 frames call Locate
    if (locates) Spacer(Modifier.width(LOCATE_ROOM))
  }
}
