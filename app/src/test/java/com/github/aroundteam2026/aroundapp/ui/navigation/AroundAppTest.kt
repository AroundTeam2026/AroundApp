// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPoster
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToChat
import com.github.aroundteam2026.aroundapp.ui.completion.navigateToCompletion
import com.github.aroundteam2026.aroundapp.ui.map.MapMode
import com.github.aroundteam2026.aroundapp.ui.map.MapScreen
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewContent
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewOnFakes
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewStatus
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewUiState
import com.github.aroundteam2026.aroundapp.ui.overview.testOverviewRow
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageOnFakes
import com.github.aroundteam2026.aroundapp.ui.venuepage.navigateToVenuePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AroundAppTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController

  /** The quest the last venue page shown was asked to arrive at and to focus on. */
  private var pageQuests: Pair<String?, String?>? = null

  /** Stands in for MainActivity's: the route of a notification the test taps. */
  private val opened = OpenedRoute()

  private fun launch(
      app: @Composable () -> Unit = {
        AroundApp(
            explorerUid = "explorer",
            onSignOut = {},
            overview = { onOpenQuest, onJoinParty -> OverviewOnFakes(onOpenQuest, onJoinParty) },
        )
      }
  ) = composeTestRule.setContent { CompositionLocalProvider(LocalOpenedRoute provides opened, app) }

  /** Shows the app with stand-ins for the tabs' screens and for a proof being written. */
  private fun launchWithProof() = launch {
    navController = rememberNavController()
    AroundApp(
        explorerUid = "explorer",
        onSignOut = {},
        navController = navController,
        screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
        completion = { _, _, _ -> HalfFilledProof() },
    )
  }

  /** Opens the proof form of a reservation from the tab in use, and writes twice in it. */
  private fun writeAProof() {
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread { navController.navigateToCompletion(RESERVATION_ID, "Café") }
    repeat(2) { composeTestRule.onNodeWithTag(PROOF).performClick() }
  }

  /** Taps a notification that names [route], as MainActivity hands it on. */
  private fun tapNotification(route: String) {
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread { opened.open(route) }
    composeTestRule.waitForIdle()
  }

  /** Shows the app with stand-ins for the tabs' screens, to check the navigation alone. */
  private fun launchTabs() = launch {
    AroundApp(
        explorerUid = "explorer",
        onSignOut = {},
        screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
    )
  }

  /**
   * Shows the app with a controller the test can navigate with, stand-ins for the tabs' screens,
   * and the venue page on in-memory repositories.
   */
  private fun launchWithNavController() = launch {
    navController = rememberNavController()
    AroundApp(
        explorerUid = "explorer",
        onSignOut = {},
        navController = navController,
        screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
        venuePage = { venueId, questId, focusQuestId, onBack, onSubmitProof ->
          pageQuests = questId to focusQuestId
          VenuePageOnFakes(venueId, onBack, onSubmitProof, arrivalQuestId = questId)
        },
    )
  }

  private val mapMode = mutableStateOf(MapMode.QUESTS)

  /** What the chat stand-in was given to close itself and to open the map with. */
  private lateinit var closeChat: () -> Unit
  private lateinit var exploreQuests: () -> Unit

  /**
   * Shows the app with a controller the test can navigate with, stand-ins for the tabs' screens,
   * and a stand-in for the chat that shows its id and keeps what it needs to close itself.
   */
  private fun launchWithChat() = launch {
    navController = rememberNavController()
    AroundApp(
        explorerUid = "explorer",
        onSignOut = {},
        navController = navController,
        screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
        mapMode = mapMode,
        chat = { chatId, onBack, onExploreQuests ->
          closeChat = onBack
          exploreQuests = onExploreQuests
          Text("chat:$chatId", Modifier.testTag(CHAT_STUB))
        },
    )
  }

  private fun openChat(chatId: String = "a_b") {
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread { navController.navigateToChat(chatId) }
    composeTestRule.waitForIdle()
  }

  private fun assertChatShown(chatId: String) {
    composeTestRule.onNodeWithTag(CHAT_STUB).assertTextEquals("chat:$chatId")
  }

  /** Opens a chat from [tab], sets the map to Explorers mode, and taps "Explore quests". */
  private fun exploreQuestsFrom(tab: Tab) {
    launchWithChat()
    if (tab != Tab.QUESTS) select(tab)
    mapMode.value = MapMode.EXPLORERS
    openChat()
    composeTestRule.runOnUiThread { exploreQuests() }
    composeTestRule.waitForIdle()
  }

  /** Opens a venue's page from the tab in use, as a tap on its card will. */
  private fun openVenuePage() {
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread { navController.navigateToVenuePage("venue-1") }
    composeTestRule.waitForIdle()
  }

  /** Opens a venue's page as a tap on its card on the map does. */
  private fun openFromMap(venueId: String, questId: String = "quest-1") {
    composeTestRule.waitForIdle()
    composeTestRule.runOnUiThread { navController.openVenueFromMap(venueId, questId) }
    composeTestRule.waitForIdle()
  }

  private fun select(tab: Tab) {
    composeTestRule.onNodeWithTag(tab.tabTag).performClick()
  }

  /** Only [tab] is selected, and only its screen is shown. */
  private fun assertShowing(tab: Tab) {
    composeTestRule.waitForIdle()
    Tab.entries.forEach {
      val tabNode = composeTestRule.onNodeWithTag(it.tabTag)
      val screenNode = composeTestRule.onNodeWithTag(it.screenTag)
      if (it == tab) {
        tabNode.assertIsSelected()
        screenNode.assertIsDisplayed()
      } else {
        tabNode.assertIsNotSelected()
        screenNode.assertDoesNotExist()
      }
    }
  }

  @Test
  fun theChatOpensForItsId() {
    launchWithChat()

    openChat("a_b")

    assertChatShown("a_b")
  }

  @Test
  fun aChatIdWithReservedCharactersArrivesAsItIs() {
    launchWithChat()

    openChat("a/b?c=d&e%20f")

    assertChatShown("a/b?c=d&e%20f")
  }

  @Test
  fun theChatHasNoTabScreenBehindIt() {
    launchWithChat()
    select(Tab.PROFILE)

    openChat()

    composeTestRule.onNodeWithTag(Tab.PROFILE.screenTag).assertDoesNotExist()
  }

  @Test
  fun backFromTheChatReturnsToTheTabItWasOpenedFrom() {
    launchWithChat()
    select(Tab.PROFILE)
    openChat()

    composeTestRule.pressBack()

    composeTestRule.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    assertShowing(Tab.PROFILE)
  }

  @Test
  fun theChatsBackArrowReturnsToTheTabItWasOpenedFrom() {
    launchWithChat()
    select(Tab.MAP)
    openChat()

    composeTestRule.runOnUiThread { closeChat() }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    assertShowing(Tab.MAP)
  }

  // A fast double tap on "Start chat" would otherwise stack the chat twice
  @Test
  fun aDoubleTapOnStartChatOpensTheChatOnce() {
    launchWithChat()
    select(Tab.MAP)
    composeTestRule.runOnUiThread {
      navController.navigateToChat("a_b")
      navController.navigateToChat("a_b")
    }
    composeTestRule.waitForIdle()

    composeTestRule.pressBack()

    assertShowing(Tab.MAP)
  }

  @Test
  fun closingTheChatTwiceClosesOnlyTheChat() {
    launchWithChat()
    select(Tab.MAP)
    openChat()

    composeTestRule.runOnUiThread {
      closeChat()
      closeChat()
    }
    composeTestRule.waitForIdle()

    assertShowing(Tab.MAP)
  }

  @Test
  fun exploreQuestsFromTheMapTabShowsTheMapInQuestsMode() {
    exploreQuestsFrom(Tab.MAP)

    composeTestRule.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    assertShowing(Tab.MAP)
    assertEquals(MapMode.QUESTS, mapMode.value)
  }

  @Test
  fun exploreQuestsFromTheProfileTabShowsTheMapInQuestsMode() {
    exploreQuestsFrom(Tab.PROFILE)

    composeTestRule.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    assertShowing(Tab.MAP)
    assertEquals(MapMode.QUESTS, mapMode.value)
  }

  @Test
  fun exploreQuestsFromTheQuestsTabShowsTheMapInQuestsMode() {
    exploreQuestsFrom(Tab.QUESTS)

    composeTestRule.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    assertShowing(Tab.MAP)
    assertEquals(MapMode.QUESTS, mapMode.value)
  }

  // Back from the map reached this way leaves like from any tab, not into the chat again
  @Test
  fun backFromTheMapAfterExploreQuestsReturnsToQuests() {
    exploreQuestsFrom(Tab.PROFILE)

    composeTestRule.pressBack()

    assertShowing(Tab.QUESTS)
  }

  @Test
  fun aDoubleTapOnExploreQuestsClosesOnlyTheChat() {
    launchWithChat()
    select(Tab.PROFILE)
    openChat()

    composeTestRule.runOnUiThread {
      exploreQuests()
      exploreQuests()
    }
    composeTestRule.waitForIdle()

    assertShowing(Tab.MAP)
    composeTestRule.pressBack()
    assertShowing(Tab.QUESTS)
  }

  @Test
  fun exploreQuestsAfterTheChatWasClosedDoesNothing() {
    launchWithChat()
    select(Tab.PROFILE)
    openChat()
    composeTestRule.runOnUiThread { closeChat() }
    composeTestRule.waitForIdle()
    mapMode.value = MapMode.EXPLORERS

    composeTestRule.runOnUiThread { exploreQuests() }
    composeTestRule.waitForIdle()

    assertShowing(Tab.PROFILE)
    assertEquals(MapMode.EXPLORERS, mapMode.value)
  }

  @Test
  fun startsOnQuests() {
    launch()
    assertShowing(Tab.QUESTS)
  }

  @Test
  fun eachTabShowsItsScreen() {
    launchTabs()
    Tab.entries.reversed().forEach {
      select(it)
      assertShowing(it)
    }
  }

  @Test
  fun theMapTabShowsTheMap() {
    // The app's own map would read Firestore, so the Map tab shows the map on in-memory
    // repositories
    val map =
        MapViewModel(
            FakeLocationRepository(null),
            FakeQuestRepository(),
            FakeVenueRepository(),
            FakeConnectivityRepository(),
        )
    launch {
      AroundApp(
          explorerUid = "explorer",
          onSignOut = {},
          screen = { tab ->
            if (tab == Tab.MAP)
                MapScreen(map, onFocusQuest = { _, _ -> }, onOpenQuest = { _, _ -> })
            else Text(tab.route, Modifier.testTag(tab.screenTag))
          },
      )
    }
    select(Tab.MAP)

    composeTestRule.onNodeWithTag(C.Tag.MAP).assertIsDisplayed()
  }

  @Test
  fun theQuestsTabShowsTheOverview() {
    launch()

    composeTestRule.onNodeWithTag(Tab.QUESTS.screenTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.OVERVIEW_TITLE).assertIsDisplayed()
  }

  /**
   * Shows the app with the overview listing [overviewRow], whose quest the venue page on fakes
   * offers, then taps that row.
   */
  private fun openQuestFromOverview() {
    launch {
      navController = rememberNavController()
      AroundApp(
          explorerUid = "explorer",
          onSignOut = {},
          navController = navController,
          venuePage = { venueId, questId, _, onBack, onSubmitProof ->
            VenuePageOnFakes(
                venueId,
                onBack,
                onSubmitProof,
                approvedQuestId = "fox",
                arrivalQuestId = questId,
            )
          },
          overview = { onOpenQuest, onJoinParty ->
            OverviewContent(
                OverviewUiState(OverviewStatus.LOADED, listOf(overviewRow())),
                onOpenQuest,
                onRetry = {},
                onCancel = {},
                onJoinParty = onJoinParty,
                onSendNewProof = { _, _ -> },
            )
          },
      )
    }
    composeTestRule.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_reservation-1").performClick()
    composeTestRule.waitForIdle()
  }

  /** The overview shows again in the Quests tab, with no venue page left behind it. */
  private fun assertBackOnTheOverview() {
    assertShowing(Tab.QUESTS)
    composeTestRule.onNodeWithTag(C.Tag.OVERVIEW_TITLE).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  // The row passes its venue's and its quest's ids, and its quest's details open at once
  @Test
  fun aRowOfTheOverviewOpensItsQuestsDetails() {
    openQuestFromOverview()

    composeTestRule.onNodeWithTag(C.Tag.QUEST_DETAIL_SCREEN).assertIsDisplayed()
    val arguments = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.let {
        it.getString(Routes.VENUE_ID) to it.getString(Routes.QUEST_ID)
      }
    }
    assertEquals("venue-1" to "fox", arguments)
  }

  // The explorer never saw the venue's list, so Back skips it
  @Test
  fun backFromTheDetailsOfARowReturnsToTheOverview() {
    openQuestFromOverview()

    composeTestRule.pressBack()

    assertBackOnTheOverview()
  }

  @Test
  fun theBackArrowOfTheDetailsOfARowReturnsToTheOverview() {
    openQuestFromOverview()

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()
    composeTestRule.waitForIdle()

    assertBackOnTheOverview()
  }

  // Otherwise no tab is selected while a screen opened from a tab is shown
  @Test
  fun aScreenOpenedFromATabKeepsThatTabSelected() {
    launchWithNavController()
    openVenuePage()

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.QUESTS.tabTag).assertIsSelected()
  }

  // The tab would otherwise be stuck on the opened screen, with no way back through the bar
  @Test
  fun reselectingTheTabInUseReturnsToItsOwnScreen() {
    launchWithNavController()
    openVenuePage()
    select(Tab.QUESTS)

    assertShowing(Tab.QUESTS)
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  // Leaving a tab keeps what was opened from it; coming back shows it, and the tab, again
  @Test
  fun switchingTabsKeepsTheScreenOpenedFromATab() {
    launchWithNavController()
    openVenuePage()
    select(Tab.MAP)
    assertShowing(Tab.MAP)

    select(Tab.QUESTS)
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.QUESTS.tabTag).assertIsSelected()
  }

  // The map's card passes the venue's id, which the venue page loads
  @Test
  fun aVenueCardOnTheMapOpensThatVenuesPage() {
    launchWithNavController()
    select(Tab.MAP)
    openFromMap("venue-1")

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    val venueId = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.getString(Routes.VENUE_ID)
    }
    assertEquals("venue-1", venueId)
  }

  // The card's quest is focused on, not opened: its details would hide the venue's other quests
  @Test
  fun aQuestCardOnTheMapFocusesItsQuestOnTheVenuesPage() {
    launchWithNavController()
    select(Tab.MAP)
    openFromMap("venue-1", "quest/&?1")

    assertEquals(null to "quest/&?1", pageQuests)
  }

  // A fast double tap on a card would otherwise stack the venue's page twice
  @Test
  fun aDoubleTapOnACardOpensTheVenuePageOnce() {
    launchWithNavController()
    select(Tab.MAP)
    openFromMap("venue-1")
    openFromMap("venue-1")
    composeTestRule.pressBack()

    assertShowing(Tab.MAP)
  }

  @Test
  fun backFromAnyTabReturnsToQuests() {
    launchTabs()
    select(Tab.MAP)
    select(Tab.PROFILE)
    composeTestRule.pressBack()
    assertShowing(Tab.QUESTS)
  }

  @Test
  fun reselectingATabDoesNotStackIt() {
    launchTabs()
    select(Tab.MAP)
    select(Tab.MAP)
    composeTestRule.pressBack()
    assertShowing(Tab.QUESTS)
  }

  // Map, not Quests: Quests stays at the bottom of the back stack, so its state would survive even
  // if switching tabs did not save it.
  @Test
  fun eachTabKeepsItsOwnState() {
    launch { AroundApp(explorerUid = "explorer", onSignOut = {}, screen = { CounterScreen(it) }) }
    select(Tab.MAP)
    repeat(2) { composeTestRule.onNodeWithTag(Tab.MAP.screenTag).performClick() }

    select(Tab.PROFILE)
    composeTestRule.onNodeWithTag(Tab.PROFILE.screenTag).assertTextEquals("0")

    select(Tab.MAP)
    composeTestRule.onNodeWithTag(Tab.MAP.screenTag).assertTextEquals("2")
  }

  // #711: the proof left half-written in the Map tab comes back with that tab
  @Test
  fun aTappedNotificationShowsQuestsAndKeepsAProofOpenInAnotherTab() {
    launchWithProof()
    select(Tab.MAP)
    writeAProof()

    tapNotification(NotificationRoutes.QUESTS)
    assertShowing(Tab.QUESTS)
    assertNull(opened.route)

    select(Tab.MAP)
    composeTestRule.onNodeWithTag(PROOF).assertTextEquals("2")
    composeTestRule.onNodeWithTag(Tab.MAP.tabTag).assertIsSelected()
  }

  // #711: going back to the Quests tab's own screen would drop what was written
  @Test
  fun aTappedNotificationKeepsAProofOpenFromTheQuestsTab() {
    launchWithProof()
    writeAProof()

    tapNotification(NotificationRoutes.QUESTS)

    composeTestRule.onNodeWithTag(PROOF).assertTextEquals("2")
    composeTestRule.onNodeWithTag(Tab.QUESTS.tabTag).assertIsSelected()
    assertNull(opened.route)
  }

  @Test
  fun aChatNotificationAtLaunchOpensItsEncodedIdAndIsConsumed() {
    val id = "alice/bob ?#"
    opened.open(
        Intent()
            .putExtra(NotificationPoster.EXTRA_ROUTE, NotificationRoutes.CHAT)
            .putExtra(NotificationPoster.EXTRA_CHAT_ID, id)
    )
    launchWithChat()

    assertChatShown(id)
    assertNull(opened.route)
    composeTestRule.runOnUiThread { closeChat() }
    assertShowing(Tab.QUESTS)
  }

  @Test
  fun aChatNotificationSwitchesChatsWithoutStackingRepeatedTaps() {
    launchWithChat()
    select(Tab.PROFILE)
    openChat("first")

    composeTestRule.runOnUiThread {
      opened.open(
          Intent()
              .putExtra(NotificationPoster.EXTRA_ROUTE, NotificationRoutes.CHAT)
              .putExtra(NotificationPoster.EXTRA_CHAT_ID, "second")
      )
    }
    assertChatShown("second")
    assertNull(opened.route)
    composeTestRule.runOnUiThread {
      opened.open(
          Intent()
              .putExtra(NotificationPoster.EXTRA_ROUTE, NotificationRoutes.CHAT)
              .putExtra(NotificationPoster.EXTRA_CHAT_ID, "second")
      )
    }
    assertChatShown("second")
    composeTestRule.runOnUiThread { closeChat() }
    assertShowing(Tab.PROFILE)
  }

  @Test
  fun aBlankChatNotificationDoesNotReplaceAPendingDestination() {
    opened.open(NotificationRoutes.QUESTS)
    opened.open(intent = null)
    opened.open(Intent())
    opened.open(NotificationRoutes.CHAT, "   ")
    assertEquals(NotificationRoutes.QUESTS, opened.route)
  }

  // Whoever signs in next mustn't be shown a route the last session left waiting
  @Test
  fun aWaitingRouteIsDroppedWhenTheAppLeaves() {
    var signedIn by mutableStateOf(true)
    launch {
      if (signedIn) {
        AroundApp(
            explorerUid = "explorer",
            onSignOut = {},
            screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
        )
      }
    }
    tapNotification(NotificationRoutes.VENUE_DASHBOARD)
    assertEquals(NotificationRoutes.VENUE_DASHBOARD, opened.route)

    composeTestRule.runOnUiThread { signedIn = false }
    composeTestRule.waitForIdle()
    assertNull(opened.route)
  }

  // A malformed chat notification and a venue notification must not open an explorer screen
  @Test
  fun aTappedNotificationForAnotherScreenWaitsForIt() {
    launchTabs()
    select(Tab.PROFILE)

    tapNotification(NotificationRoutes.CHAT)
    assertShowing(Tab.PROFILE)
    assertNull(opened.route)
    tapNotification(NotificationRoutes.VENUE_DASHBOARD)
    assertShowing(Tab.PROFILE)
    assertEquals(NotificationRoutes.VENUE_DASHBOARD, opened.route)
  }
}

private const val PROOF = "proof"

/** Stands in for a proof being written: its taps outlive leaving it only with its saved state. */
@Composable
private fun HalfFilledProof() {
  var written by rememberSaveable { mutableIntStateOf(0) }
  Text("$written", Modifier.testTag(PROOF).clickable { written++ })
}

private const val CHAT_STUB = "chat_stub"

/** An accepted quest at the venue `venue-1`. */
private fun overviewRow() =
    testOverviewRow(venueId = "venue-1", reward = null, address = null, slotStart = 0L)

/** Counts its taps; the count outlives leaving the tab only if navigation saved its state. */
@Composable
private fun CounterScreen(tab: Tab) {
  var count by rememberSaveable { mutableIntStateOf(0) }
  Text("$count", Modifier.testTag(tab.screenTag).clickable { count++ })
}
