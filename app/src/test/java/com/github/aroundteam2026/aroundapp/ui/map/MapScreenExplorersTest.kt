// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.GatedDirectChats
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.ExplorerPresence
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Tests the map's Quests / Explorers switch, and what the Explorers mode changes on the map. */
@RunWith(AndroidJUnit4::class)
class MapScreenExplorersTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val here = Location(46.5220, 6.6330)
  private val mapViewModel =
      MapViewModel(
          FakeLocationRepository(here),
          ScriptedQuestRepository.of(MutableStateFlow(listOf(testQuest(venueId = "cafe")))),
          FakeVenueRepository(listOf(testVenue(id = "cafe", name = "Café Lumen"))),
          FakeConnectivityRepository(),
      )
  private val presences = FakePresenceRepository()
  private val listings = RefusableListings(presences)
  /** Where the explorers' search finds the user; null while the position is unknown. */
  private val explorerLocations = FakeLocationRepository(here)
  private val users = FakeUserRepository()
  private val fakeChats = FakeDirectChatRepository()

  private val chats = GatedDirectChats(fakeChats)
  private val pictureRepository = FakeUserPictureRepository { byteArrayOf(1, 2, 3) }

  /** Where the explorers' pictures come from; set before the map is first shown. */
  private var pictures: UserPictureRepository = FakeUserPictureRepository()
  /** Whether the explorers' search finds the phone online. */
  private val explorersConnectivity = FakeConnectivityRepository()
  private val explorersViewModel by lazy {
    NearbyExplorersViewModel(
        explorerUid = "me",
        locationRepository = explorerLocations,
        presenceRepository = listings,
        userRepository = users,
        connectivityRepository = explorersConnectivity,
        chatRepository = chats,
        pictureRepository = pictures,
    )
  }
  private val openedChats = mutableListOf<String>()
  private var hoistedMode: MutableState<MapMode>? = null
  /** Whether the map is in the composition; false stands for the explorer having switched tabs. */
  private val showMap = mutableStateOf(true)
  private var chatsButton: MapChats? = null
  private val explorers by lazy {
    MapExplorers(explorersViewModel, onChatStarted = { openedChats += it })
  }

  /** The map, with the location permission granted, with or without the explorers' switch. */
  @Composable
  private fun MapWithExplorers(withExplorers: Boolean) {
    val dialog =
        PermissionDialog(mapOf(ACCESS_FINE_LOCATION to true, ACCESS_COARSE_LOCATION to true))
    AroundAppTheme {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
        val mode = hoistedMode
        if (!showMap.value) return@CompositionLocalProvider
        if (mode == null) {
          MapScreen(
              mapViewModel,
              onFocusQuest = { _, _ -> },
              onOpenQuest = { _, _ -> },
              explorers = explorers.takeIf { withExplorers },
              chats = chatsButton,
              showOfflineBanner = false,
          )
        } else {
          MapScreen(
              mapViewModel,
              onFocusQuest = { _, _ -> },
              onOpenQuest = { _, _ -> },
              explorers = explorers.takeIf { withExplorers },
              mode = mode,
              showOfflineBanner = false,
          )
        }
      }
    }
  }

  /** Shows the map with the explorers' switch, the location permission granted. */
  private fun show(withExplorers: Boolean = true) {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    composeTestRule.setContent { MapWithExplorers(withExplorers) }
    composeTestRule.waitForIdle()
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun pickExplorers() {
    node(C.Tag.MAP_MODE_EXPLORERS).performClick()
    composeTestRule.waitForIdle()
  }

  private fun pickQuests() {
    node(C.Tag.MAP_MODE_QUESTS).performClick()
    composeTestRule.waitForIdle()
  }

  // #736: "My chats" opens from the map, in either mode, as the FF.1 frames place it
  @Test
  fun theChatButtonShowsInBothModesAndOpensMyChats() {
    var opens = 0
    chatsButton = MapChats(openCount = 2) { opens++ }
    show()

    node(C.Tag.MAP_CHATS_BUTTON).assertIsDisplayed()
    pickExplorers()
    node(C.Tag.MAP_CHATS_BUTTON).assertIsDisplayed().performClick()

    assertEquals(1, opens)
  }

  @Test
  fun withoutChatsThereIsNoChatButton() {
    show()

    node(C.Tag.MAP_CHATS_BUTTON).assertDoesNotExist()
  }

  @Test
  fun theChatButtonShowsEvenWithoutTheExplorersSwitch() {
    chatsButton = MapChats(openCount = 0) {}
    show(withExplorers = false)

    node(C.Tag.MAP_CHATS_BUTTON).assertIsDisplayed()
    node(C.Tag.MAP_MODE_SWITCH).assertDoesNotExist()
  }

  @Test
  fun withoutExplorersThereIsNoSwitchAndQuestsAreUnchanged() {
    show(withExplorers = false)

    node(C.Tag.MAP_MODE_SWITCH).assertDoesNotExist()
    node(C.Tag.NEARBY_BUTTON).assertIsDisplayed()
  }

  @Test
  fun theMapStartsInQuestsMode() {
    show()

    node(C.Tag.MAP_MODE_SWITCH).assertIsDisplayed()
    node(C.Tag.MAP_MODE_QUESTS).assertIsSelected()
    node(C.Tag.MAP_MODE_EXPLORERS).assertIsNotSelected()
    node(C.Tag.NEARBY_BUTTON).assertIsDisplayed()
  }

  @Test
  fun explorersModeHidesTheQuests() {
    show()

    pickExplorers()

    node(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
    node(C.Tag.NEARBY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun explorersModeHidesTheOpenNearbyQuests() {
    show()
    node(C.Tag.NEARBY_BUTTON).performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()

    pickExplorers()

    node(C.Tag.NEARBY_OVERLAY).assertDoesNotExist()
  }

  @Test
  fun backInExplorersModeLeavesTheHiddenNearbyQuestsOpen() {
    show()
    mapViewModel.onNearbyOpen()
    pickExplorers()

    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }

    assertTrue(mapViewModel.uiState.value.showsNearby)
  }

  @Test
  fun switchingBackToQuestsShowsTheNearbyQuestsAndFiltersAgain() {
    show()
    val filters = NearbyFilters(distance = DistanceFilter.entries.first { it.maxMeters != null })
    mapViewModel.onFiltersChange(filters)
    mapViewModel.onNearbyOpen()
    composeTestRule.waitForIdle()

    pickExplorers()
    pickQuests()

    node(C.Tag.MAP_MODE_QUESTS).assertIsSelected()
    node(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()
    assertEquals(filters, mapViewModel.uiState.value.filters)
  }

  @Test
  fun theModeSurvivesRotation() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent { MapWithExplorers(withExplorers = true) }
    pickExplorers()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.waitForIdle()

    node(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
    node(C.Tag.NEARBY_BUTTON).assertDoesNotExist()
  }

  private fun openExplorersList() {
    pickExplorers()
    node(C.Tag.EXPLORERS_BUTTON).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun thePillOnlyShowsInExplorersMode() {
    show()
    node(C.Tag.EXPLORERS_BUTTON).assertDoesNotExist()

    pickExplorers()

    node(C.Tag.EXPLORERS_BUTTON).assertIsDisplayed()
    node(C.Tag.NEARBY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun thePillOpensTheNearbyExplorersInTheSheet() {
    show()

    openExplorersList()

    node(C.Tag.NEARBY_OVERLAY).assertIsDisplayed()
    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
    node(C.Tag.EXPLORERS_BUTTON).assertDoesNotExist()
  }

  @Test
  fun backClosesTheExplorersList() {
    show()
    openExplorersList()

    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()

    node(C.Tag.NEARBY_OVERLAY).assertDoesNotExist()
    node(C.Tag.EXPLORERS_BUTTON).assertIsDisplayed()
  }

  @Test
  fun theExplorersListIsHiddenInQuestsModeAndStillOpenBackInExplorersMode() {
    show()
    openExplorersList()

    pickQuests()
    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertDoesNotExist()
    node(C.Tag.NEARBY_OVERLAY).assertDoesNotExist()
    pickExplorers()

    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
  }

  // The listing was refused once while online: only "Try again" loads it again (#913)
  @Test
  fun tryAgainLoadsTheExplorersAgainAfterAFailure() {
    listings.refusals = 1
    show()
    openExplorersList()
    node(C.Tag.EXPLORERS_STATUS).assertTextEquals(string(R.string.explorers_failed))

    node(C.Tag.EXPLORERS_RETRY).performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
    node(C.Tag.EXPLORERS_RETRY).assertDoesNotExist()
  }

  // With the list closed, the map itself says the load failed, as for the quests (#949)
  @Test
  fun aFailedLoadShowsABannerWhoseTryAgainLoadsTheExplorers() {
    listings.refusals = 1
    show()
    pickExplorers()
    node(C.Tag.EXPLORERS_ERROR_BANNER).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.map_explorers_failed)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.map_load_failed_detail)).assertIsDisplayed()
    node(C.Tag.EXPLORERS_EMPTY).assertDoesNotExist()

    node(C.Tag.EXPLORERS_TRY_AGAIN).performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORERS_ERROR_BANNER).assertDoesNotExist()
    node(C.Tag.EXPLORERS_EMPTY).assertIsDisplayed()
  }

  @Test
  fun theFailureBannerShowsNeitherInQuestsModeNorOverTheOpenList() {
    listings.refusals = 1
    show()
    pickExplorers()
    node(C.Tag.EXPLORERS_ERROR_BANNER).assertIsDisplayed()

    pickQuests()
    node(C.Tag.EXPLORERS_ERROR_BANNER).assertDoesNotExist()

    openExplorersList()
    node(C.Tag.EXPLORERS_ERROR_BANNER).assertDoesNotExist()
    node(C.Tag.EXPLORERS_STATUS).assertTextEquals(string(R.string.explorers_failed))
  }

  // Offline, the offline banner says why, and "Try again" can't help: they load once back online
  @Test
  fun offlineAFailedLoadShowsNoBanner() {
    explorersConnectivity.online.value = false
    listings.refusals = 1
    show()
    // The map counts the device offline once the disconnect lasted a moment
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(OFFLINE_HINT_DELAY_MS))
    pickExplorers()

    node(C.Tag.EXPLORERS_ERROR_BANNER).assertDoesNotExist()
    openExplorersList()
    node(C.Tag.EXPLORERS_STATUS).assertTextEquals(string(R.string.explorers_failed))
  }

  // Location turned on from the quick settings doesn't leave the app: only "Try again" finds it
  @Test
  fun tryAgainFindsThePositionOnceItIsKnown() {
    explorerLocations.location = null
    show()
    openExplorersList()
    node(C.Tag.EXPLORERS_STATUS).assertTextEquals(string(R.string.explorers_no_location))

    explorerLocations.location = here
    node(C.Tag.EXPLORERS_RETRY).performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
    node(C.Tag.EXPLORERS_RETRY).assertDoesNotExist()
  }

  /** Lena, an explorer, shows herself near the user, with the picture at [pictureUrl] if given. */
  private fun showLena(pictureUrl: String? = null) {
    runBlocking {
      users.createUser(
          User("lena", "Lena M.", Role.EXPLORER, createdAt = 0L, pictureUrl = pictureUrl)
      )
      presences.show("lena", Location(46.5225, 6.6330), System.currentTimeMillis() + HOUR_MILLIS)
    }
  }

  // Opening the list after a trip lists who is around the new position (#914)
  @Test
  fun openingTheListAfterMovingListsTheExplorersAroundTheNewPosition() {
    showLena()
    show()
    pickExplorers()
    explorerLocations.location = Location(here.lat + 0.1, here.lng)

    node(C.Tag.EXPLORERS_BUTTON).performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORER_CARD).assertDoesNotExist()
    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
  }

  // Only opening the list looks for the position again, not closing it
  @Test
  fun closingTheListDoesNotLookForThePositionAgain() {
    show()
    openExplorersList()
    val lookups = explorerLocations.calls

    composeTestRule.onNodeWithContentDescription(string(R.string.explorers_close)).performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORERS_BUTTON).assertIsDisplayed()
    assertEquals(lookups, explorerLocations.calls)
  }

  @Test
  fun tappingACardOpensThatExplorersProfileSheet() {
    showLena()
    show()
    openExplorersList()
    composeTestRule.waitUntil(WAIT_MILLIS) {
      composeTestRule.onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD)).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD))[0].performClick()

    composeTestRule.waitForIdle()
    node(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()
  }

  /** Lena is around; the list is open on her card, and her sheet is shown. */
  private fun showLenasSheet() {
    runBlocking {
      users.createUser(User("lena", "Lena M.", Role.EXPLORER, createdAt = 0L))
      presences.show("lena", Location(46.5225, 6.6330), System.currentTimeMillis() + HOUR_MILLIS)
    }
    show()
    openExplorersList()
    openLenasSheetFromTheList()
  }

  private fun openLenasSheetFromTheList() {
    composeTestRule.waitUntil(WAIT_MILLIS) {
      composeTestRule.onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD)).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD))[0].performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()
  }

  private fun tapStartChat() {
    node(C.Tag.EXPLORER_PROFILE_START_CHAT).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun startChatOpensTheChatAndClosesTheSheet() {
    showLenasSheet()

    tapStartChat()

    assertEquals(listOf(directChatId("me", "lena")), openedChats)
    node(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  @Test
  fun whileTheChatIsBeingStartedStartChatIsOffAndTheChatOpensOnce() {
    chats.gate = CompletableDeferred()
    showLenasSheet()

    tapStartChat()
    node(C.Tag.EXPLORER_PROFILE_START_CHAT).assertIsNotEnabled()
    assertEquals(emptyList<String>(), openedChats)
    chats.gate!!.complete(Unit)
    composeTestRule.waitForIdle()

    assertEquals(listOf(directChatId("me", "lena")), openedChats)
  }

  @Test
  fun aFailedStartKeepsTheSheetOpenWithAnErrorAndStartChatOnToTryAgain() {
    fakeChats.forcedFailure = IOException("down")
    showLenasSheet()

    tapStartChat()

    node(C.Tag.EXPLORER_PROFILE_SHEET).assertIsDisplayed()
    node(C.Tag.EXPLORER_PROFILE_START_FAILED).assertIsDisplayed()
    node(C.Tag.EXPLORER_PROFILE_START_CHAT).assertIsEnabled()
    assertEquals(emptyList<String>(), openedChats)
  }

  @Test
  fun tryingAgainAfterAFailureOpensTheChat() {
    fakeChats.forcedFailure = IOException("down")
    showLenasSheet()
    tapStartChat()
    fakeChats.forcedFailure = null

    tapStartChat()

    assertEquals(listOf(directChatId("me", "lena")), openedChats)
    node(C.Tag.EXPLORER_PROFILE_SHEET).assertDoesNotExist()
  }

  @Test
  fun theErrorIsForgottenWhenTheSheetIsClosed() {
    fakeChats.forcedFailure = IOException("down")
    showLenasSheet()
    tapStartChat()

    node(C.Tag.EXPLORER_PROFILE_CLOSE).performClick()
    composeTestRule.waitForIdle()
    openLenasSheetFromTheList()

    node(C.Tag.EXPLORER_PROFILE_START_FAILED).assertDoesNotExist()
  }

  @Test
  fun closingTheSheetWhileTheChatIsBeingStartedOpensNothing() {
    chats.gate = CompletableDeferred()
    showLenasSheet()
    tapStartChat()

    node(C.Tag.EXPLORER_PROFILE_CLOSE).performClick()
    composeTestRule.waitForIdle()
    chats.gate!!.complete(Unit)
    composeTestRule.waitForIdle()

    assertEquals(emptyList<String>(), openedChats)
  }

  @Test
  fun leavingExplorersModeWhileTheChatIsBeingStartedOpensNothing() {
    val mode = mutableStateOf(MapMode.EXPLORERS)
    hoistedMode = mode
    chats.gate = CompletableDeferred()
    showLenasSheet()
    tapStartChat()

    composeTestRule.runOnUiThread { mode.value = MapMode.QUESTS }
    composeTestRule.waitForIdle()
    chats.gate!!.complete(Unit)
    composeTestRule.waitForIdle()

    assertEquals(emptyList<String>(), openedChats)
  }

  @Test
  fun theCallerCanSetTheMode() {
    val mode = mutableStateOf(MapMode.QUESTS)
    hoistedMode = mode
    show()
    node(C.Tag.MAP_MODE_QUESTS).assertIsSelected()

    composeTestRule.runOnUiThread { mode.value = MapMode.EXPLORERS }
    composeTestRule.waitForIdle()
    node(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
    pickQuests()

    assertEquals(MapMode.QUESTS, mode.value)
  }

  // The pins, the list and the sheet share the ViewModel's pictures: a picture is downloaded once,
  // however often the list is opened
  @Test
  fun anExplorersPictureIsDownloadedOnceHoweverOftenTheListIsOpened() {
    val downloads = seedAnExplorerWithAPicture()
    show()

    repeat(2) {
      openExplorersList()
      composeTestRule.waitUntil(WAIT_MILLIS) {
        composeTestRule
            .onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD))
            .fetchSemanticsNodes()
            .isNotEmpty()
      }
      composeTestRule.runOnUiThread {
        composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
      }
      composeTestRule.waitForIdle()
    }

    assertEquals(listOf(PICTURE), downloads)
  }

  @Test
  fun inQuestsModeNoExplorersPictureIsDownloaded() {
    val downloads = seedAnExplorerWithAPicture()

    show()
    composeTestRule.waitForIdle()

    assertEquals(emptyList<String>(), downloads)
  }

  // #861: the ViewModel outlives the map (the tabs screen owns it), so leaving the map must stop
  // the explorers' pictures from downloading off-screen, and coming back must start them again
  @Test
  fun leavingTheMapStopsDownloadingExplorersPictures() {
    val downloads = countDownloads()
    // Held above the map, as the tabs screen holds it, so coming back keeps Explorers mode
    hoistedMode = mutableStateOf(MapMode.EXPLORERS)
    show()

    composeTestRule.runOnUiThread { showMap.value = false }
    composeTestRule.waitForIdle()
    showLena(PICTURE)
    composeTestRule.waitForIdle()
    assertEquals(emptyList<String>(), downloads)

    composeTestRule.runOnUiThread { showMap.value = true }
    composeTestRule.waitForIdle()
    assertEquals(listOf(PICTURE), downloads)
  }

  /** Lena shows herself with a picture that can't be downloaded; the locations asked for. */
  private fun seedAnExplorerWithAPicture(): List<String> {
    val downloads = countDownloads()
    showLena(PICTURE)
    return downloads
  }

  /** Pictures come from an empty repository; the locations asked for. */
  private fun countDownloads(): List<String> {
    // Nothing was uploaded there, so the fake fails to download any picture
    val empty = FakeUserPictureRepository()
    pictures = empty
    return empty.downloads
  }

  // What the ViewModel loaded for the pins is what the list's cards show, from the moment it opens
  @Test
  fun theListShowsThePicturesTheScreenLoaded() {
    val uploaded = runBlocking {
      pictureRepository.upload("lena", Uri.parse("content://p")).getOrThrow()
    }
    pictures = pictureRepository
    showLena(uploaded)
    show()

    openExplorersList()

    composeTestRule.waitUntil(WAIT_MILLIS) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD_PICTURE), useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
  }

  @Test
  fun theOpenExplorersListSurvivesRotation() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent { MapWithExplorers(withExplorers = true) }
    openExplorersList()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.waitForIdle()

    node(C.Tag.EXPLORERS_SHEET_EMPTY).assertIsDisplayed()
  }

  // Lena has an hour left: asking for two leaves her out of the view model's explorers, which both
  // the pins and the list draw, and the filters survive rotation
  @Test
  fun theExplorersFiltersNarrowThePinsAndTheListAndSurviveRotation() {
    showLena()
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent { MapWithExplorers(withExplorers = true) }
    openExplorersList()
    composeTestRule.waitUntil(WAIT_MILLIS) {
      composeTestRule.onAllNodes(hasTestTag(C.Tag.EXPLORER_CARD)).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithContentDescription(string(R.string.explorers_filters)).performClick()
    composeTestRule.onNodeWithText(string(R.string.explorers_filter_3_h)).performClick()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.waitForIdle()

    assertEquals(emptyList<NearbyExplorer>(), explorersViewModel.uiState.value.explorers)
    node(C.Tag.EXPLORER_CARD).assertDoesNotExist()
    node(C.Tag.NEARBY_FILTERS_ON).assertIsDisplayed()
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  @Test
  fun withNoExplorerAroundExplorersModeSaysSo() {
    show()

    pickExplorers()

    node(C.Tag.EXPLORERS_EMPTY).assertIsDisplayed()
  }

  @Test
  fun questsModeDoesNotSayThereAreNoExplorers() {
    show()

    node(C.Tag.EXPLORERS_EMPTY).assertDoesNotExist()
  }

  private companion object {
    const val HOUR_MILLIS = 60 * 60 * 1000L
    const val PICTURE = "gs://bucket/user-pictures/lena/1"
    const val WAIT_MILLIS = 5_000L
  }
}

/** Delegates to [inner], refusing the next [refusals] listings of the explorers nearby. */
private class RefusableListings(private val inner: PresenceRepository) :
    PresenceRepository by inner {
  var refusals = 0

  override fun observeNearby(bounds: GeoBounds, now: Long): Flow<List<ExplorerPresence>> = flow {
    if (refusals > 0) {
      refusals--
      throw IOException("PERMISSION_DENIED")
    }
    emitAll(inner.observeNearby(bounds, now))
  }
}
