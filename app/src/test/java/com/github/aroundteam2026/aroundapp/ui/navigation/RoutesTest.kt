// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.dashboard.dashboardDestination
import com.github.aroundteam2026.aroundapp.ui.dashboard.navigateToDashboard
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewOnFakes
import com.github.aroundteam2026.aroundapp.ui.quest.create.createQuestDestination
import com.github.aroundteam2026.aroundapp.ui.quest.create.createQuestFactoryOnFakes
import com.github.aroundteam2026.aroundapp.ui.quest.create.editQuestDestination
import com.github.aroundteam2026.aroundapp.ui.quest.create.navigateToCreateQuest
import com.github.aroundteam2026.aroundapp.ui.quest.create.navigateToEditQuest
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageOnFakes
import com.github.aroundteam2026.aroundapp.ui.venuepage.navigateToVenuePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [Routes]: explorer routes are registered in [AroundApp], venue routes are not, and every
 * route opens its screen.
 */
@RunWith(AndroidJUnit4::class)
class RoutesTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController

  /** Shows the explorer's app. */
  private fun launchApp() {
    composeTestRule.setContent {
      navController = rememberNavController()
      AroundApp(
          explorerUid = "explorer",
          onSignOut = {},
          navController = navController,
          venuePage = { venueId, questId, _, onBack, onSubmitProof ->
            VenuePageOnFakes(venueId, onBack, onSubmitProof, arrivalQuestId = questId)
          },
          overview = { onOpenQuest, onJoinParty -> OverviewOnFakes(onOpenQuest, onJoinParty) },
      )
    }
    composeTestRule.waitForIdle()
  }

  /** Shows a stand-in for the venue's NavHost, which registers the venue routes. */
  private fun launchVenueGraph() {
    composeTestRule.setContent {
      navController = rememberNavController()
      NavHost(navController, startDestination = VENUE_START) {
        composable(VENUE_START) { Text("Venue home", Modifier.testTag(VENUE_START)) }
        createQuestDestination(
            onClose = { navController.popBackStack() },
            factory = createQuestFactoryOnFakes(),
        )
        editQuestDestination(
            onClose = { navController.popBackStack() },
            factory = { createQuestFactoryOnFakes() },
        )
        dashboardDestination()
      }
    }
    composeTestRule.waitForIdle()
  }

  private fun open(action: NavController.() -> Unit) {
    composeTestRule.runOnUiThread { navController.action() }
    composeTestRule.waitForIdle()
  }

  private fun registered(routes: List<String>) = composeTestRule.runOnUiThread {
    routes.filter { navController.graph.findNode(it) != null }
  }

  /** Checks that the stub tagged [tag] is shown. */
  private fun assertStub(tag: String) {
    composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(composeTestRule.activity.getString(R.string.coming_soon))
        .assertIsDisplayed()
  }

  // Two routes with the same name would make one screen unreachable
  @Test
  fun routesAreUnique() {
    assertEquals(Routes.ALL.size, Routes.ALL.toSet().size)
  }

  // Catches an explorer route added to Routes but never registered, which would crash when opened
  @Test
  fun everyExplorerRouteIsRegisteredInTheApp() {
    launchApp()
    assertEquals(Routes.EXPLORER, registered(Routes.EXPLORER))
  }

  // Venue screens live in the venue's own NavHost, so an explorer can't reach them
  @Test
  fun noVenueRouteIsRegisteredInTheExplorersApp() {
    launchApp()
    assertEquals(emptyList<String>(), registered(Routes.VENUE))
  }

  @Test
  fun venuePageOpensTheVenuesPage() {
    launchApp()
    open { navigateToVenuePage("venue-1") }

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(composeTestRule.activity.getString(R.string.coming_soon))
        .assertDoesNotExist()
  }

  // An id with a slash would otherwise be read as two path segments and match no route
  @Test
  fun venuePageReceivesAnIdWithReservedCharacters() {
    launchApp()
    open { navigateToVenuePage("a b/c?d") }

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    val venueId = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.getString(Routes.VENUE_ID)
    }
    assertEquals("a b/c?d", venueId)
  }

  // "venue_page/" matches no route: opening it would crash the app
  @Test
  fun aBlankVenueIdOpensNothingInsteadOfCrashing() {
    launchApp()
    open { navigateToVenuePage(" ") }

    composeTestRule.onNodeWithTag(Tab.QUESTS.screenTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  // A quest id with a slash would otherwise end the query and reach the page cut short
  @Test
  fun venuePageReceivesTheQuestToOpen() {
    launchApp()
    open { navigateToVenuePage("venue-1", "a b/c?d") }

    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertIsDisplayed()
    val questId = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.getString(Routes.QUEST_ID)
    }
    assertEquals("a b/c?d", questId)
  }

  @Test
  fun aVenuePageOpenedWithoutAQuestHasNone() {
    launchApp()
    open { navigateToVenuePage("venue-1") }

    val questId = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.getString(Routes.QUEST_ID)
    }
    assertNull(questId)
  }

  @Test
  fun theChatIsAnExplorerRouteRegisteredInTheApp() {
    launchApp()

    assertTrue(Routes.CHAT in Routes.EXPLORER)
    assertEquals(listOf(Routes.CHAT), registered(listOf(Routes.CHAT)))
  }

  @Test
  fun theJoinPartyRouteCarriesTheCodeOnlyWhenGiven() {
    assertEquals("join_party", Routes.joinParty())
    assertEquals("join_party?partyCode=7KQM42", Routes.joinParty("7KQM42"))
  }

  @Test
  fun theChatRouteEncodesItsId() {
    assertEquals("chat/a%2Fb%3Fc", Routes.chat("a/b?c"))
  }

  @Test
  fun theVenueChatRouteEncodesItsId() {
    assertEquals("venue_chat/a%2Fb%3Fc", Routes.venueChat("a/b?c"))
  }

  @Test
  fun theVenueChatRouteRefusesABlankId() {
    assertThrows(IllegalArgumentException::class.java) { Routes.venueChat("") }
    assertThrows(IllegalArgumentException::class.java) { Routes.venueChat("  ") }
  }

  @Test
  fun theChatRouteRefusesABlankId() {
    assertThrows(IllegalArgumentException::class.java) { Routes.chat("") }
    assertThrows(IllegalArgumentException::class.java) { Routes.chat("  ") }
  }

  @Test
  fun theVenuePageRouteRefusesABlankId() {
    assertThrows(IllegalArgumentException::class.java) { Routes.venuePage("") }
  }

  // The venue's page must not be a dead end: Back returns to where it was opened from
  @Test
  fun backFromTheVenuePageReturnsToThePreviousScreen() {
    launchApp()
    open { navigateToVenuePage("venue-1") }
    composeTestRule.pressBack()

    composeTestRule.onNodeWithTag(Tab.QUESTS.screenTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  @Test
  fun theVenuePagesBackArrowReturnsToThePreviousScreen() {
    launchApp()
    open { navigateToVenuePage("venue-1") }
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_BACK).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(Tab.QUESTS.screenTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.VENUE_PAGE_SCREEN).assertDoesNotExist()
  }

  @Test
  fun createQuestOpensTheFormInTheVenueGraph() {
    launchVenueGraph()
    open { navigateToCreateQuest() }
    composeTestRule.onNodeWithTag(C.Tag.CREATE_QUEST_SCREEN).assertIsDisplayed()
  }

  @Test
  fun editQuestOpensTheFormInTheVenueGraph() {
    launchVenueGraph()
    open { navigateToEditQuest("quest/1?x") }
    composeTestRule.onNodeWithTag(C.Tag.CREATE_QUEST_SCREEN).assertIsDisplayed()
    val questId = composeTestRule.runOnUiThread {
      navController.currentBackStackEntry?.arguments?.getString(Routes.QUEST_ID)
    }
    assertEquals("quest/1?x", questId)
  }

  @Test
  fun aBlankQuestIdEditsNothingInsteadOfCrashing() {
    launchVenueGraph()
    open { navigateToEditQuest(" ") }
    composeTestRule.onNodeWithTag(VENUE_START).assertIsDisplayed()
  }

  @Test
  fun theEditQuestRouteRefusesABlankId() {
    assertThrows(IllegalArgumentException::class.java) { Routes.editQuest("") }
  }

  @Test
  fun dashboardOpensItsStubInTheVenueGraph() {
    launchVenueGraph()
    open { navigateToDashboard() }
    assertStub(C.Tag.DASHBOARD_STUB)
  }

  // Single-top: opening the same stub twice needs only one Back to leave it
  @Test
  fun openingTheSameStubTwiceDoesNotStackIt() {
    launchVenueGraph()
    open { navigateToCreateQuest() }
    open { navigateToCreateQuest() }
    composeTestRule.pressBack()

    composeTestRule.onNodeWithTag(VENUE_START).assertIsDisplayed()
  }

  private companion object {
    const val VENUE_START = "venue_start"
  }
}
