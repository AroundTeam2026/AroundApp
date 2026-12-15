// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.chat.VenueMessagesViewModel
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToVenueChat
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToVenueMessages
import com.github.aroundteam2026.aroundapp.ui.chat.venueChatDestination
import com.github.aroundteam2026.aroundapp.ui.chat.venueChatFactory
import com.github.aroundteam2026.aroundapp.ui.chat.venueMessagesDestination
import com.github.aroundteam2026.aroundapp.ui.dashboard.VenueDashboardScreen
import com.github.aroundteam2026.aroundapp.ui.quest.list.VenueQuestsScreen
import com.github.aroundteam2026.aroundapp.ui.venue.VenueProfileScreen
import com.github.aroundteam2026.aroundapp.ui.venue.VenueProfileViewModel

/** The venue's top-level destinations, one per tab of its bottom bar. */
enum class VenueTab(
    override val route: String,
    @param:StringRes override val label: Int,
    @param:DrawableRes override val icon: Int,
    override val tabTag: String,
    override val screenTag: String,
) : BottomTab {
  /** The venue's reservations, the proofs to review, and its chats. */
  DASHBOARD(
      "venue_home_dashboard",
      R.string.dashboard_title,
      R.drawable.ic_dashboard,
      C.Tag.VENUE_DASHBOARD_TAB,
      C.Tag.VENUE_DASHBOARD_SCREEN,
  ),

  /** The venue's quests, to create and edit. */
  QUESTS(
      "venue_home_quests",
      R.string.tab_quests,
      R.drawable.ic_quests,
      C.Tag.VENUE_QUESTS_TAB,
      C.Tag.VENUE_QUESTS_SCREEN,
  ),

  /** The venue's details and its sign-out. */
  PROFILE(
      "venue_home_profile",
      R.string.tab_profile,
      R.drawable.ic_profile,
      C.Tag.VENUE_PROFILE_TAB,
      C.Tag.PROFILE_SCREEN,
  ),
}

/** The tab the venue home opens on, the leftmost one, and that Back returns to. */
private val VENUE_START_TAB = VenueTab.DASHBOARD

/** The tabs whose screens place the offline banner themselves, where Figma draws it. */
private val VENUE_INLINE_BANNER_TABS = setOf(VenueTab.DASHBOARD)

/**
 * The venue's home, where a signed-in venue lands: the selected tab's screen above a bottom bar of
 * Dashboard, Quests and Profile (see [BottomTabScaffold]).
 *
 * The Dashboard tab shows the venue's reservations and the proofs to review (see
 * [VenueDashboardScreen]); tapping a proof calls [onOpenProof]. The Quests tab lists the venue's
 * quests (see [VenueQuestsScreen]); its "New quest" buttons call [onCreateQuest], so the venue's
 * NavHost opens the create-quest form full screen above the home (see [venueDestinations]). Tapping
 * a quest calls [onEditQuest], which opens the same form to edit it.
 *
 * The Dashboard's chat button opens the venue's Messages, and a row there, or "Message the party"
 * on an approved reservation, opens its chat. Both open within the tabs, from this home's own
 * NavHost, so the Dashboard tab stays selected. The Dashboard's avatar opens the Profile tab.
 *
 * @param onCreateQuest Opens the form where the venue creates a quest.
 * @param onEditQuest Opens the form editing the quest of an id.
 * @param onSignOut Signs the venue out, from the Profile tab.
 * @param venueQuestsFactory Builds the Quests tab's ViewModel; tests pass one on fakes.
 * @param dashboardFactory Builds the Dashboard tab's ViewModel; tests pass one on fakes.
 * @param venueProfileFactory Builds the Profile tab's ViewModel; tests pass one on fakes.
 * @param onEditDetails Opens the venue's details form, from "Edit details" on the Profile tab.
 * @param onOpenProof Opens the Review proof screen of a completion's id.
 * @param messagesFactory Builds the ViewModel of the Messages the Dashboard opens; tests pass one
 *   on fakes.
 * @param chatFactory Builds the ViewModel of the chat of a reservation's id, which a row of the
 *   Messages or "Message the party" on the Dashboard opens; tests pass one on fakes.
 * @param screen Draws the screen of a tab; tests pass their own to check the navigation alone.
 * @param connectivityRepository Tells the shell when the device is offline; tests pass a fake.
 */
@Composable
fun VenueHome(
    onCreateQuest: () -> Unit,
    onSignOut: () -> Unit,
    venueQuestsFactory: ViewModelProvider.Factory,
    dashboardFactory: ViewModelProvider.Factory,
    onOpenProof: (String) -> Unit = {},
    onEditQuest: (String) -> Unit = {},
    venueProfileFactory: ViewModelProvider.Factory = VenueProfileViewModel.factory(),
    onEditDetails: () -> Unit = {},
    messagesFactory: ViewModelProvider.Factory = VenueMessagesViewModel.factory(),
    chatFactory: (reservationId: String) -> ViewModelProvider.Factory = ::venueChatFactory,
    navController: NavHostController = rememberNavController(),
    screen: @Composable (VenueTab) -> Unit = {
      VenueTabScreen(
          it,
          onCreateQuest,
          onSignOut,
          venueQuestsFactory,
          dashboardFactory,
          onOpenProof,
          onEditQuest,
          venueProfileFactory,
          onEditDetails,
          navController::navigateToVenueMessages,
          navController::navigateToVenueChat,
          onOpenProfile = {
            navController.openTab(VenueTab.PROFILE, VenueTab.entries, VENUE_START_TAB)
          },
      )
    },
    connectivityRepository: ConnectivityRepository? = null,
) {
  // A tapped notification for the venue shows the Dashboard tab (#711)
  ShowOpenedRoute(navController, accepts = { it == NotificationRoutes.VENUE_DASHBOARD }) {
    navController.showTab(VenueTab.DASHBOARD, VenueTab.entries, VENUE_START_TAB)
  }
  BottomTabScaffold(
      tabs = VenueTab.entries,
      startTab = VENUE_START_TAB,
      navController = navController,
      navBarTag = C.Tag.VENUE_NAV_BAR,
      screen = screen,
      modifier = Modifier.testTag(C.Tag.VENUE_HOME),
      connectivityRepository = connectivityRepository,
      inlineBannerTabs = VENUE_INLINE_BANNER_TABS,
      // The Messages place the banner under their header, as the Dashboard does, and the chat says
      // it is offline in its message field instead, as the party's does
      inlineBannerRoutes = setOf(Routes.VENUE_MESSAGES, Routes.VENUE_CHAT),
  ) {
    venueMessagesDestination(navController, messagesFactory, navController::navigateToVenueChat)
    venueChatDestination(navController, chatFactory)
  }
}

/** The screen of [tab]. */
@Composable
private fun VenueTabScreen(
    tab: VenueTab,
    onCreateQuest: () -> Unit,
    onSignOut: () -> Unit,
    venueQuestsFactory: ViewModelProvider.Factory,
    dashboardFactory: ViewModelProvider.Factory,
    onOpenProof: (String) -> Unit,
    onEditQuest: (String) -> Unit,
    venueProfileFactory: ViewModelProvider.Factory,
    onEditDetails: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenProfile: () -> Unit,
) =
    when (tab) {
      VenueTab.DASHBOARD ->
          VenueDashboardScreen(
              viewModel(factory = dashboardFactory),
              Modifier.testTag(tab.screenTag),
              onOpenProof = onOpenProof,
              onOpenMessages = onOpenMessages,
              onOpenProfile = onOpenProfile,
              onOpenChat = onOpenChat,
          )
      VenueTab.QUESTS ->
          VenueQuestsScreen(
              viewModel(factory = venueQuestsFactory),
              onCreateQuest,
              Modifier.testTag(tab.screenTag),
              onEditQuest = onEditQuest,
          )
      VenueTab.PROFILE ->
          VenueProfileScreen(
              viewModel(factory = venueProfileFactory),
              onSignOut,
              Modifier.testTag(tab.screenTag),
              onEditDetails,
          )
    }
