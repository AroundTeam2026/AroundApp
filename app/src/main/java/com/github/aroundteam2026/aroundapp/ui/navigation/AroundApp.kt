// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.Chat
import com.github.aroundteam2026.aroundapp.ui.chat.ChatViewModel
import com.github.aroundteam2026.aroundapp.ui.chat.MyChatsScreen
import com.github.aroundteam2026.aroundapp.ui.chat.MyChatsViewModel
import com.github.aroundteam2026.aroundapp.ui.chat.chatDestination
import com.github.aroundteam2026.aroundapp.ui.chat.myChatsDestination
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToChat
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToMyChats
import com.github.aroundteam2026.aroundapp.ui.completion.Completion
import com.github.aroundteam2026.aroundapp.ui.completion.CompletionViewModel
import com.github.aroundteam2026.aroundapp.ui.completion.completionDestination
import com.github.aroundteam2026.aroundapp.ui.completion.navigateToCompletion
import com.github.aroundteam2026.aroundapp.ui.joinparty.JoinParty
import com.github.aroundteam2026.aroundapp.ui.joinparty.JoinPartyViewModel
import com.github.aroundteam2026.aroundapp.ui.joinparty.joinPartyDestination
import com.github.aroundteam2026.aroundapp.ui.joinparty.navigateToJoinParty
import com.github.aroundteam2026.aroundapp.ui.map.MapChats
import com.github.aroundteam2026.aroundapp.ui.map.MapExplorers
import com.github.aroundteam2026.aroundapp.ui.map.MapMode
import com.github.aroundteam2026.aroundapp.ui.map.MapScreen
import com.github.aroundteam2026.aroundapp.ui.map.NearbyAcceptViewModel
import com.github.aroundteam2026.aroundapp.ui.map.NearbyExplorersViewModel
import com.github.aroundteam2026.aroundapp.ui.overview.HistoryScreen
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewScreen
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewViewModel
import com.github.aroundteam2026.aroundapp.ui.overview.historyDestination
import com.github.aroundteam2026.aroundapp.ui.overview.navigateToHistory
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileScreen
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePage
import com.github.aroundteam2026.aroundapp.ui.venuepage.navigateToVenuePage
import com.github.aroundteam2026.aroundapp.ui.venuepage.venuePageDestination
import java.time.Clock

/** The explorer's top-level destinations, one per tab of the bottom bar. */
enum class Tab(
    override val route: String,
    @param:StringRes override val label: Int,
    @param:DrawableRes override val icon: Int,
    override val tabTag: String,
    override val screenTag: String,
) : BottomTab {
  /** The explorer's quests, where the app opens. */
  QUESTS(
      "quests",
      R.string.tab_quests,
      R.drawable.ic_quests,
      C.Tag.QUESTS_TAB,
      C.Tag.QUESTS_SCREEN,
  ),

  /** The quests and explorers around. */
  MAP("map", R.string.tab_map, R.drawable.ic_map, C.Tag.MAP_TAB, C.Tag.MAP_SCREEN),

  /** The explorer's profile, with their visibility, quest history and sign-out. */
  PROFILE(
      "profile",
      R.string.tab_profile,
      R.drawable.ic_profile,
      C.Tag.PROFILE_TAB,
      C.Tag.PROFILE_SCREEN,
  ),
}

/** The tab the app opens on, and that Back returns to before leaving the app. */
private val START_TAB = Tab.QUESTS

/** The tabs whose screens place the offline banner themselves, where Figma draws it. */
private val INLINE_BANNER_TABS = setOf(Tab.QUESTS, Tab.MAP)

/**
 * The explorer's home: the selected tab's screen above a bottom navigation bar (see
 * [BottomTabScaffold]).
 *
 * @param onSignOut Supplies the Profile sign-out action.
 * @param screen Draws the screen of a tab; tests pass their own to check the navigation alone.
 * @param explorerUid The signed-in explorer, who accepts quests on a venue's page.
 * @param venuePage Draws a venue's page, given its id, the quest whose details it opens at once if
 *   any, the quest it scrolls to and picks if any, its back action and what its "Submit proof"
 *   button opens; tests pass their own so the page doesn't read Firestore.
 * @param overview Draws the Quests tab's overview, given what opens a quest's details on its
 *   venue's page and what opens the Join a party screen; tests pass their own so the overview
 *   doesn't read Firestore.
 * @param chat Draws a direct chat, given its id, what closes it, what the chat's "Explore quests"
 *   button calls, and what a party code tapped in a message calls, which opens Join a party with
 *   the code filled in; tests pass their own so the chat doesn't read Firestore.
 * @param myChats Draws the explorer's open chats, given what closes it, what opens a chat and what
 *   its "Find explorers" button calls; tests pass their own so it doesn't read Firestore.
 * @param mapMode The mode of the map: "Explore quests" in a chat sets it to Quests, and "Find
 *   explorers" in "My chats" to Explorers.
 * @param joinParty Draws the screen where the explorer joins a party by its code, given the code it
 *   opens with, if any, what closes it, and what to call once the party is joined, which shows the
 *   Quests tab; tests pass their own so it doesn't read Firestore.
 * @param completion Draws the screen where the explorer completes a reservation's quest, given the
 *   reservation's id, the venue's name and what closes it; tests pass their own so it doesn't read
 *   Firestore.
 * @param history Draws the quest history, given what closes it; tests pass their own so it doesn't
 *   read Firestore.
 * @param profileScreen Draws the Profile tab, given what opens the quest history.
 */
@Composable
fun AroundApp(
    explorerUid: String,
    navController: NavHostController = rememberNavController(),
    onSignOut: () -> Unit,
    venuePage:
        @Composable
        (
            venueId: String,
            questId: String?,
            focusQuestId: String?,
            onBack: () -> Unit,
            onSubmitProof: (reservationId: String, venueName: String) -> Unit,
        ) -> Unit =
        { venueId, questId, focusQuestId, onBack, onSubmitProof ->
          VenuePage(venueId, questId, focusQuestId, explorerUid, onBack, onSubmitProof)
        },
    chat:
        @Composable
        (
            chatId: String,
            onBack: () -> Unit,
            onExploreQuests: () -> Unit,
            onJoinParty: (code: String) -> Unit,
        ) -> Unit =
        { chatId, onBack, onExploreQuests, onJoinParty ->
          Chat(
              chatId,
              onBack,
              onExploreQuests,
              onJoinParty,
              ChatViewModel.factory(LocalAppContainer.current, chatId),
              Clock.systemDefaultZone(),
          )
        },
    completion: @Composable (reservationId: String, venueName: String, close: () -> Unit) -> Unit =
        { reservationId, venueName, close ->
          Completion(
              venueName,
              close,
              CompletionViewModel.factory(LocalAppContainer.current, reservationId, explorerUid),
          )
        },
    myChats:
        @Composable
        (
            close: () -> Unit,
            onOpenChat: (chatId: String) -> Unit,
            onFindExplorers: () -> Unit,
        ) -> Unit =
        { close, onOpenChat, onFindExplorers ->
          MyChatsScreen(
              viewModel(factory = MyChatsViewModel.factory(LocalAppContainer.current, explorerUid)),
              close,
              onOpenChat,
              onFindExplorers,
          )
        },
    joinParty: @Composable (code: String?, close: () -> Unit, joined: () -> Unit) -> Unit =
        { code, close, joined ->
          JoinParty(
              close,
              joined,
              JoinPartyViewModel.factory(LocalAppContainer.current, explorerUid, code),
          )
        },
    overview:
        @Composable
        (
            onOpenQuest: (venueId: String, questId: String) -> Unit,
            onJoinParty: () -> Unit,
        ) -> Unit =
        { onOpenQuest, onJoinParty ->
          OverviewScreen(explorerUid, onOpenQuest, onJoinParty, navController::navigateToCompletion)
        },
    history: @Composable (close: () -> Unit) -> Unit = { close ->
      HistoryScreen(
          viewModel(factory = OverviewViewModel.factory(LocalAppContainer.current, explorerUid)),
          close,
          navController::openVenue,
      )
    },
    profileScreen: @Composable (onOpenHistory: () -> Unit) -> Unit = { ProfileScreen(onSignOut) },
    mapMode: MutableState<MapMode> = rememberSaveable { mutableStateOf(MapMode.QUESTS) },
    screen: @Composable (Tab) -> Unit = {
      TabScreen(it, navController, explorerUid, mapMode, overview, profileScreen)
    },
) {
  ShowOpenedRoute(
      navController,
      accepts = {
        it == NotificationRoutes.QUESTS ||
            it == NotificationRoutes.HISTORY ||
            it.startsWith("${NotificationRoutes.CHAT}/")
      },
  ) { notificationRoute ->
    when (notificationRoute) {
      NotificationRoutes.QUESTS -> navController.showTab(Tab.QUESTS, Tab.entries, START_TAB)
      NotificationRoutes.HISTORY -> {
        // The history opens from the Profile, whose tab stays selected under it
        navController.showTab(Tab.PROFILE, Tab.entries, START_TAB)
        navController.navigateToHistory()
      }
      // Unlike a double tap on Start chat, a notification can name a different open chat.
      // Single top avoids stacking repeat taps and replaces a chat already on top.
      else -> navController.navigate(notificationRoute) { launchSingleTop = true }
    }
  }
  BottomTabScaffold(
      tabs = Tab.entries,
      startTab = START_TAB,
      navController = navController,
      navBarTag = C.Tag.NAV_BAR,
      screen = screen,
      modifier = Modifier.testTag(C.Tag.APP),
      inlineBannerTabs = INLINE_BANNER_TABS,
      // The venue's page and a quest's details show the offline card where Figma places it, and
      // the proof form shows its own, saying when a photo will be sent later
      // The chat shows its own offline banner under its header
      inlineBannerRoutes = setOf(Routes.VENUE_PAGE, Routes.COMPLETE_QUEST, Routes.CHAT),
  ) {
    // Explorer screens only: the venue's screens belong to the venue's own NavHost
    venuePageDestination(
        onBack = { navController.popBackStack() },
        onSubmitProof = navController::navigateToCompletion,
        page = venuePage,
    )
    completionDestination(navController, screen = completion)
    // A party joined from a chat shows the Quests tab, where its quest now is, as one joined from
    // there does; Back still returns to the chat
    joinPartyDestination(
        navController,
        onJoined = { navController.openTab(Tab.QUESTS, Tab.entries, START_TAB) },
        screen = joinParty,
    )
    historyDestination(navController, screen = history)
    // Opened from the map, whose tab stays selected; "Find explorers" shows them there
    myChatsDestination(navController) { close ->
      myChats(close, navController::navigateToChat) {
        mapMode.value = MapMode.EXPLORERS
        close()
      }
    }
    chatDestination(navController) { chatId, close ->
      chat(
          chatId,
          close,
          {
            // Once, whatever the number of taps: the chat's own close does nothing the second time
            if (navController.currentDestination?.route == Routes.CHAT) {
              mapMode.value = MapMode.QUESTS
              close()
              // The map itself, from any tab, even with "My chats" open on it
              navController.openTab(Tab.MAP, Tab.entries, START_TAB)
            }
          },
          // Over the chat, which Join a party closes back to
          navController::navigateToJoinParty,
      )
    }
  }
}

/**
 * Opens the page of the venue with [venueId], scrolled to its quest [questId], when the quest's
 * card on the map is tapped.
 */
internal fun NavHostController.openVenueFromMap(venueId: String, questId: String) =
    openVenue(venueId, focusQuestId = questId)

/**
 * Opens the page of the venue with [venueId] from a tab, with the details of its quest [questId]
 * open if given, or scrolled to its quest [focusQuestId] if given. A tap that arrives once a
 * venue's page is open, such as the second of a fast double tap, opens nothing.
 */
internal fun NavHostController.openVenue(
    venueId: String,
    questId: String? = null,
    focusQuestId: String? = null,
) {
  if (currentDestination?.route == Routes.VENUE_PAGE) return
  navigateToVenuePage(venueId, questId, focusQuestId)
}

/**
 * The screen of [tab].
 *
 * @param navController opens a venue's page when its card on the map is tapped, a quest's details
 *   on it when the quest is tapped in the map's nearby quests or its row in the overview is, and
 *   the Join a party screen from the overview.
 * @param explorerUid the signed-in explorer, who accepts quests from the map's nearby quests and
 *   starts chats with the explorers around.
 * @param mapMode the mode of the map.
 * @param overview draws the Quests tab's overview, given what opens a quest's details and the Join
 *   a party screen.
 * @param profileScreen draws the Profile tab, given what opens the quest history.
 */
@Composable
private fun TabScreen(
    tab: Tab,
    navController: NavHostController,
    explorerUid: String,
    mapMode: MutableState<MapMode>,
    overview:
        @Composable
        (
            onOpenQuest: (venueId: String, questId: String) -> Unit,
            onJoinParty: () -> Unit,
        ) -> Unit,
    profileScreen: @Composable (onOpenHistory: () -> Unit) -> Unit,
) =
    when (tab) {
      Tab.MAP -> {
        val nearby =
            viewModel<NearbyExplorersViewModel>(
                factory = NearbyExplorersViewModel.factory(LocalAppContainer.current, explorerUid)
            )
        val openChats by nearby.openChatCount.collectAsStateWithLifecycle()
        MapScreen(
            onFocusQuest = navController::openVenueFromMap,
            onOpenQuest = navController::openVenue,
            acceptViewModel =
                viewModel(
                    factory = NearbyAcceptViewModel.factory(LocalAppContainer.current, explorerUid)
                ),
            explorers = MapExplorers(nearby, onChatStarted = navController::navigateToChat),
            chats = MapChats(openChats, navController::navigateToMyChats),
            mode = mapMode,
        )
      }
      // The tab keeps its own tag, whatever the overview becomes
      Tab.QUESTS ->
          Box(Modifier.fillMaxSize().testTag(tab.screenTag)) {
            overview(navController::openVenue, navController::navigateToJoinParty)
          }
      Tab.PROFILE -> profileScreen(navController::navigateToHistory)
    }
