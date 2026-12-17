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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.map.marker.MarkerDefaults
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalShowOfflineBanner
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBanner
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import kotlinx.coroutines.launch

/**
 * The explorer's map, framing [MapViewModel.NEARBY_RADIUS_METERS] around them, without Google's
 * place icons (see [mapStyle]).
 *
 * Each venue on screen with valid quests has a pin that opens into a card, which opens the venue's
 * page; a tap on the map closes it. Pins that overlap at the camera's zoom show as one marker with
 * their count, which zooms in when tapped: until they separate, or as far as keeps them all on the
 * map, where those still overlapping stay grouped. The "Nearby quests" pill opens the nearby quests
 * over the map, closed by Back or by opening a card; pulled up, they stop under the banners.
 * Banners offer to turn the location on or, when the venues failed to load, to try again.
 *
 * @param cameraPositionState Where the camera is; tests pass their own to read it.
 * @param onFocusQuest Opens the page of the venue with this id, scrolled to the quest with this id
 *   without opening its details, when the quest's card is tapped.
 * @param onOpenQuest Opens the details of the quest with this id on its venue's page, when it is
 *   tapped in the nearby quests.
 * @param acceptViewModel Accepts the nearby quests from their "Accept quest", and says once in a
 *   snackbar that the server refused a booking. Without it, there is no "Accept quest".
 * @param explorers Adds the Quests / Explorers switch. Explorers mode hides the quests and pins
 *   each explorer around, whose sheet's "Start chat" calls [MapExplorers.onChatStarted] once the
 *   chat started; switching back shows the quests as they were. Without it, the map only shows
 *   quests.
 * @param chats Adds the round chat button, whose badge counts the open chats and which opens "My
 *   chats". Without it, there is none.
 * @param mode The mode the map is in, which the caller may also set. Survives rotation by default.
 * @param showOfflineBanner Overlays the offline banner at the top of the map; by default, while the
 *   shell says the device is offline.
 */
@Composable
fun MapScreen(
    viewModel: MapViewModel = viewModel(factory = MapViewModel.factory(LocalAppContainer.current)),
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
  val explorersFailed = explorersState?.showsLoadError == true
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
  val locateFailed = stringResource(R.string.map_locate_failed)
  LaunchedEffect(state.locateFailed) {
    if (state.locateFailed) {
      snackbarHostState.showSnackbar(locateFailed)
      viewModel.onLocateFailedShown()
    }
  }
  val onLocationResult: (Boolean) -> Unit = { granted ->
    viewModel.onLocationPermissionResult(granted)
    explorers?.viewModel?.onLocationPermissionResult(granted)
  }
  RequestLocationPermission(onLocationResult)
  // Rewards and explorers whose time ran out while the phone slept go as soon as the map is back
  LifecycleResumeEffect(viewModel, explorers?.viewModel) {
    viewModel.onResume()
    explorers?.viewModel?.onResume()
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

  // Pins regroup once the camera settles, at its new zoom. The open pin is never grouped
  val zoom by rememberSettledZoom(cameraPositionState)
  val overlapDp = markerStyle.dimensions.pinDiameter.value
  val pinGroups =
      remember(state.pins, state.selectedPinKey, zoom, overlapDp) {
        groupPins(state.pins, zoom, state.selectedPinKey, overlapDp)
      }
  val scope = rememberCoroutineScope()
  // The map's size in pixels, so a tap on a group keeps all its pins on it
  var mapSize by remember { mutableStateOf(IntSize.Zero) }

  fun zoomInto(group: PinGroup) {
    val dimensions = markerStyle.dimensions
    val target =
        with(density) {
          group.cameraTarget(
              currentZoom = cameraPositionState.position.zoom,
              mapWidthDp = mapSize.width.toDp().value,
              mapHeightDp = mapSize.height.toDp().value,
              marginDp = (dimensions.pinDiameter + dimensions.pointerHeight).value,
          )
        }
    scope.launch {
      cameraPositionState.animate(
          CameraUpdateFactory.newLatLngZoom(target.center.toLatLng(), target.zoom)
      )
    }
  }

  fun onMapTap(sdkMarker: PinGroup? = null) {
    val projection = cameraPositionState.projection
    val project = projection?.let { map ->
      { group: PinGroup -> map.toScreenLocation(group.location.toLatLng()) }
    }
    val hit = markerHits.find(mapTaps.take(), pinGroups, state.selectedPinKey, sdkMarker, project)
    when {
      hit == null -> viewModel.onMapClick()
      hit.isGroup -> zoomInto(hit)
      else -> openMarker(hit.pins.single())
    }
  }

  fun onAnyMapTap() = if (explorersMode) onExplorersMapTap() else onMapTap()

  BoxWithConstraints(Modifier.fillMaxSize().testTag(C.Tag.MAP_SCREEN)) {
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    // A short map's nearby sheet covers the banners pulled up, and may at rest, so it's drawn over
    // them, and the snackbar shows over it. Worked out here only, for the sheet too
    val short = maxHeight < SHORT_MAP_HEIGHT
    val sheetLayer = Modifier.zIndex(if (short) 1f else 0f)
    GoogleMap(
        modifier =
            Modifier.fillMaxSize()
                .testTag(C.Tag.MAP)
                .onSizeChanged { mapSize = it }
                .observeMapTaps(mapTaps),
        cameraPositionState = cameraPositionState,
        // Both need the permission, or the Maps SDK throws a SecurityException
        properties =
            MapProperties(
                isMyLocationEnabled = state.showsUserLocation,
                mapStyleOptions = mapStyle,
            ),
        uiSettings = MAP_UI_SETTINGS,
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
            groups = pinGroups,
            selectedPinKey = state.selectedPinKey,
            style = markerStyle,
            onMarkerClick = ::onMapTap,
        )
      }
    }
    // Explorers mode shows no pins, so no card either
    val openKey = state.selectedPinKey.takeUnless { explorersMode }
    state.pins
        .firstOrNull { it.key == openKey }
        ?.let { openPin ->
          QuestCardOverlay(
              openPin,
              anchor = {
                // Read so the card follows the camera: the projection doesn't change when it moves
                cameraPositionState.position
                cameraPositionState.projection?.toScreenLocation(openPin.location.toLatLng())
              },
              style = markerStyle,
              onCardSize = markerHits::recordCardSize,
              onOpen = { openMarker(openPin) },
          )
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
          modifier = sheetLayer,
          listOpen = explorersListOpen,
          onListOpenChange = {
            explorersListOpen = it
            if (it) explorers.viewModel.onListOpened()
          },
          onFiltersChange = explorers.viewModel::onFiltersChange,
          onPick = { pickedExplorer = it.uid },
          onRetry = explorers.viewModel::onRetry,
          pulledUpTop = maxOf(PULLED_UP_TOP, with(density) { bannersHeight.toDp() }),
          short = short,
          explorerPictures = explorerPictures,
      )
    } else if (state.showsNearby) {
      NearbyQuestOverlay(
          state.nearby,
          // The permission alone isn't a position: the phone's location may be off (#905)
          locationOn = state.positionKnown,
          // The quests stay open, so Back from the details finds them where they were
          onOpenQuest = { onOpenQuest(it.venueId, it.questId) },
          onShowOnMap = viewModel::onShowOnMap,
          onClose = viewModel::onNearbyClose,
          filters = state.filters,
          onFiltersChange = viewModel::onFiltersChange,
          pulledUpTop = maxOf(PULLED_UP_TOP, with(density) { bannersHeight.toDp() }),
          short = short,
          modifier = sheetLayer,
          acceptState = acceptState,
          onAccept = { acceptViewModel?.accept(it) },
      )
    } else {
      NearbyButton(
          viewModel::onNearbyOpen,
          Modifier.align(Alignment.BottomEnd).padding(AroundSpacing.Large),
          // The filters hide pins too (#1010), so the closed map says one is on
          filtersOn = state.filters.isActive,
      )
    }
    // Drawn after the nearby quests, so the banners stay visible and usable over the dim, except in
    // a short map, whose pulled-up sheet covers them
    Column(
        Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .onSizeChanged { bannersHeight = it.height }
            .padding(AroundSpacing.Large),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
    ) {
      MapBanners(
          state,
          showOfflineBanner,
          viewModel::onRetry,
          turnOnLocation,
          // The open list says it in its own sheet
          onRetryExplorers =
              if (explorersMode && explorersFailed && !explorersListOpen) {
                explorers.viewModel::onRetry
              } else {
                null
              },
      )
      TopControls(
          mode.takeIf { explorers != null },
          chats,
          onLocate = (viewModel::onLocate).takeIf { state.showsUserLocation },
      )
      if (!short) SnackbarHost(snackbarHostState)
    }
    if (short) {
      SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).zIndex(2f))
    }
  }
}

/**
 * None of Google's own buttons: the app draws its own [LocateButton], and the zoom buttons would
 * sit under the "Nearby quests" pill. Pinching and double-tapping still zoom.
 */
private val MAP_UI_SETTINGS =
    MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = false)

/**
 * The banners at the top of the map, in the caller's column, each saying why pins may be missing:
 * offline, the quests or the explorers failed to load, then the location, which comes last.
 *
 * @param onRetry Loads the quests again.
 * @param turnOnLocation Asks to turn the location on.
 * @param onRetryExplorers Loads the explorers again; `null` hides their failure banner.
 */
@Composable
private fun MapBanners(
    state: MapUiState,
    showOffline: Boolean,
    onRetry: () -> Unit,
    turnOnLocation: () -> Unit,
    onRetryExplorers: (() -> Unit)?,
) {
  if (showOffline) OfflineBanner()
  if (state.loadFailed) {
    LoadErrorBanner(
        stringResource(R.string.map_venues_failed),
        onRetry,
        C.Tag.VENUES_ERROR_BANNER,
        C.Tag.VENUES_TRY_AGAIN,
        retrying = state.retrying,
    )
  }
  if (onRetryExplorers != null) {
    LoadErrorBanner(
        stringResource(R.string.map_explorers_failed),
        onRetryExplorers,
        C.Tag.EXPLORERS_ERROR_BANNER,
        C.Tag.EXPLORERS_TRY_AGAIN,
    )
  }
  if (state.locationRefused) LocationBanner(turnOnLocation)
}

/**
 * The row under the banners: the Quests / Explorers switch when [mode] is given, then at the end
 * the chat button of [chats] and, with the location permission, Locate, which calls [onLocate].
 */
@Composable
private fun TopControls(mode: MutableState<MapMode>?, chats: MapChats?, onLocate: (() -> Unit)?) {
  if (mode == null && chats == null && onLocate == null) return
  Row(verticalAlignment = Alignment.CenterVertically) {
    mode?.let { MapModeSwitch(it.value, onModeChange = { picked -> it.value = picked }) }
    Spacer(Modifier.weight(1f))
    chats?.let { ChatsButton(it) }
    if (chats != null && onLocate != null) Spacer(Modifier.width(AroundSpacing.Small))
    onLocate?.let { LocateButton(it) }
  }
}
