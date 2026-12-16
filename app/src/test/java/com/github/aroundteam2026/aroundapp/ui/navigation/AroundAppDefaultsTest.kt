// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToChat
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToMyChats
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewOnFakes
import com.github.aroundteam2026.aroundapp.ui.overview.navigateToHistory
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that [AroundApp] draws the real Map tab, chat and history when not given stand-ins. The
 * main dispatcher stays paused, so the ViewModels never start and never query the real Firestore
 * (see the completion factory's test, #393).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AroundAppDefaultsTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController

  @Before
  fun setUp() {
    Dispatchers.setMain(StandardTestDispatcher())
    val app = ApplicationProvider.getApplicationContext<Application>()
    if (FirebaseApp.getApps(app).isEmpty()) FirebaseApp.initializeApp(app)
    WorkManagerTestInitHelper.initializeTestWorkManager(app)
  }

  @After fun tearDown() = Dispatchers.resetMain()

  private fun launch() {
    composeTestRule.setContent {
      WithAppContainer(FirebaseAppContainer(ApplicationProvider.getApplicationContext())) {
        navController = rememberNavController()
        AroundApp(
            explorerUid = "explorer",
            onSignOut = {},
            navController = navController,
            overview = { onOpenQuest, onJoinParty -> OverviewOnFakes(onOpenQuest, onJoinParty) },
        )
      }
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun theMapTabShowsTheMapWithItsQuestsAndExplorersSwitch() {
    launch()

    composeTestRule.onNodeWithTag(Tab.MAP.tabTag).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.MAP_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.MAP_MODE_SWITCH).assertIsDisplayed()
  }

  @Test
  fun theChatRouteShowsTheRealChatScreen() {
    launch()

    composeTestRule.runOnUiThread { navController.navigateToChat("chat-1") }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.CHAT_SCREEN).assertIsDisplayed()
  }

  @Test
  fun theHistoryRouteShowsTheRealHistoryScreen() {
    launch()

    composeTestRule.runOnUiThread { navController.navigateToHistory() }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.HISTORY_SCREEN).assertIsDisplayed()
  }

  @Test
  fun theMyChatsRouteShowsTheRealMyChatsScreen() {
    launch()

    composeTestRule.runOnUiThread { navController.navigateToMyChats() }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.MY_CHATS_SCREEN).assertIsDisplayed()
  }
}
