// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.VenueChatsOnFakes.Companion.LENA_MESSAGE
import com.github.aroundteam2026.aroundapp.ui.chat.VenueChatsOnFakes.Companion.QUEST_TITLE
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes
import com.github.aroundteam2026.aroundapp.ui.navigation.VenueHome
import com.github.aroundteam2026.aroundapp.ui.navigation.VenueTab
import com.github.aroundteam2026.aroundapp.ui.navigation.pressBack
import com.github.aroundteam2026.aroundapp.ui.quest.list.venueQuestsFactoryOnFakes
import com.github.aroundteam2026.aroundapp.ui.venue.venueProfileFactoryOnFakes
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests the venue's chat (#874) as [VenueHome] opens it, within the tabs: from a row of its
 * Messages and back to them, or from "Message the party" on the Dashboard and back to it, on a
 * venue with one open chat ([VenueChatsOnFakes]).
 */
@RunWith(AndroidJUnit4::class)
class VenueChatNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val fakes = VenueChatsOnFakes()
  private lateinit var navController: NavHostController

  @Before
  fun launch() {
    compose.setContent {
      WithAppContainer() {
        navController = rememberNavController()
        VenueHome(
            onCreateQuest = {},
            onSignOut = {},
            venueQuestsFactory = venueQuestsFactoryOnFakes(),
            dashboardFactory = fakes.dashboard,
            venueProfileFactory = venueProfileFactoryOnFakes(),
            messagesFactory = fakes.messages,
            chatFactory = { _, id -> fakes.chat(id) },
            navController = navController,
        )
      }
    }
  }

  /** Opens the Messages from the Dashboard, then the chat on their only row. */
  private fun openTheChat() {
    compose.onNodeWithTag(C.Tag.DASHBOARD_MESSAGES).performClick()
    compose.onNodeWithTag("${C.Tag.VENUE_MESSAGES_ROW}_${fakes.reservationId}").performClick()
    compose.waitForIdle()
  }

  @Test
  fun aRowOfTheMessagesOpensItsChatAsTheVenue_withTheDashboardStillSelected() {
    openTheChat()

    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertIsDisplayed()
    compose.onNodeWithText(QUEST_TITLE).assertIsDisplayed()
    compose.onNodeWithText(LENA_MESSAGE).assertIsDisplayed()
    compose.onNodeWithTag(VenueTab.DASHBOARD.tabTag).assertIsSelected()
    assertEquals(
        fakes.reservationId,
        navController.currentBackStackEntry?.arguments?.getString(Routes.RESERVATION_ID),
    )
  }

  @Test
  fun theBackButtonReturnsToTheMessages() {
    openTheChat()

    compose.onNodeWithTag(C.Tag.VENUE_CHAT_BACK).performClick()

    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertDoesNotExist()
  }

  @Test
  fun systemBackReturnsToTheMessages() {
    openTheChat()

    compose.pressBack()

    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertDoesNotExist()
  }

  /** Opens the chat from "Message the party" on its row of the Dashboard. */
  private fun messageTheParty() {
    compose.onNodeWithTag(C.Tag.DASHBOARD_ROW_MESSAGE).performScrollTo().performClick()
    compose.waitForIdle()
  }

  @Test
  fun messageThePartyOpensItsChatAsTheVenue_withTheDashboardStillSelected() {
    messageTheParty()

    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertIsDisplayed()
    compose.onNodeWithText(LENA_MESSAGE).assertIsDisplayed()
    compose.onNodeWithTag(VenueTab.DASHBOARD.tabTag).assertIsSelected()
    assertEquals(
        fakes.reservationId,
        navController.currentBackStackEntry?.arguments?.getString(Routes.RESERVATION_ID),
    )
  }

  @Test
  fun theBackButtonOfAChatOpenedFromTheDashboardReturnsToIt() {
    messageTheParty()

    compose.onNodeWithTag(C.Tag.VENUE_CHAT_BACK).performClick()

    compose.onNodeWithTag(C.Tag.VENUE_DASHBOARD_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertDoesNotExist()
  }

  @Test
  fun systemBackFromAChatOpenedFromTheDashboardReturnsToIt() {
    messageTheParty()

    compose.pressBack()

    compose.onNodeWithTag(C.Tag.VENUE_DASHBOARD_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_SCREEN).assertDoesNotExist()
  }

  // The second tap of a fast double tap arrives once the chat is open: one Back must leave it
  @Test
  fun openingAChatWhileOneIsOpenOpensNothing() {
    openTheChat()

    compose.runOnUiThread { navController.navigateToVenueChat(fakes.reservationId) }
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_BACK).performClick()

    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_SCREEN).assertIsDisplayed()
  }
}
