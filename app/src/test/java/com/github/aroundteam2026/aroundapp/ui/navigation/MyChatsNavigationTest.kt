// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToChat
import com.github.aroundteam2026.aroundapp.ui.chat.navigateToMyChats
import com.github.aroundteam2026.aroundapp.ui.map.MapMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the way to "My chats" (#736) from the map, and from it to a chat or the explorers. */
@RunWith(AndroidJUnit4::class)
class MyChatsNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController
  private val mapMode = mutableStateOf(MapMode.QUESTS)

  /** What the "My chats" stand-in was given to close itself and to act on. */
  private lateinit var closeMyChats: () -> Unit
  private lateinit var openChat: (String) -> Unit
  private lateinit var findExplorers: () -> Unit

  /** What the chat stand-in was given to show the map in Quests mode. */
  private lateinit var exploreQuests: () -> Unit

  /** The app with stand-ins for the tabs, "My chats" and the chat, on the Map tab. */
  private fun launchOnMap() {
    compose.setContent {
      WithAppContainer() {
        navController = rememberNavController()
        AroundApp(
            explorerUid = "explorer",
            onSignOut = {},
            navController = navController,
            screen = { Text(it.route, Modifier.testTag(it.screenTag)) },
            mapMode = mapMode,
            myChats = { close, onOpenChat, onFindExplorers ->
              closeMyChats = close
              openChat = onOpenChat
              findExplorers = onFindExplorers
              Text("my chats", Modifier.testTag(MY_CHATS_STUB))
            },
            chat = { chatId, _, onExploreQuests, _ ->
              exploreQuests = onExploreQuests
              Text("chat:$chatId", Modifier.testTag(CHAT_STUB))
            },
        )
      }
    }
    compose.onNodeWithTag(Tab.MAP.tabTag).performClick()
    compose.waitForIdle()
  }

  private fun openMyChats() {
    compose.runOnUiThread { navController.navigateToMyChats() }
    compose.waitForIdle()
  }

  private fun onUiThread(action: () -> Unit) {
    compose.runOnUiThread(action)
    compose.waitForIdle()
  }

  @Test
  fun myChatsOpensOverTheMapWhichStaysSelected() {
    launchOnMap()

    openMyChats()

    compose.onNodeWithTag(MY_CHATS_STUB).assertIsDisplayed()
    compose.onNodeWithTag(Tab.MAP.tabTag).assertIsSelected()
    compose.onNodeWithTag(Tab.MAP.screenTag).assertDoesNotExist()
  }

  @Test
  fun aDoubleTapOpensMyChatsOnce() {
    launchOnMap()

    openMyChats()
    openMyChats()
    compose.pressBack()

    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()
  }

  @Test
  fun itsBackButtonAndSystemBackReturnToTheMap() {
    launchOnMap()
    openMyChats()
    onUiThread { closeMyChats() }
    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()

    openMyChats()
    compose.pressBack()

    compose.onNodeWithTag(MY_CHATS_STUB).assertDoesNotExist()
    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()
  }

  @Test
  fun aRowOpensItsChatAndBackReturnsToMyChats() {
    launchOnMap()
    openMyChats()

    onUiThread { openChat("a_b") }
    compose.onNodeWithTag(CHAT_STUB).assertTextEquals("chat:a_b")
    compose.pressBack()

    compose.onNodeWithTag(MY_CHATS_STUB).assertIsDisplayed()
  }

  @Test
  fun findExplorersShowsTheMapInExplorersMode() {
    launchOnMap()
    openMyChats()

    onUiThread { findExplorers() }

    compose.onNodeWithTag(MY_CHATS_STUB).assertDoesNotExist()
    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()
    assertEquals(MapMode.EXPLORERS, mapMode.value)
  }

  // #853: closing the chat alone would show "My chats" again, which is part of the Map tab
  @Test
  fun exploreQuestsInAChatOpenedFromMyChatsShowsTheMapInQuestsMode() {
    launchOnMap()
    mapMode.value = MapMode.EXPLORERS
    openMyChats()
    onUiThread { openChat("a_b") }

    onUiThread { exploreQuests() }

    compose.onNodeWithTag(CHAT_STUB).assertDoesNotExist()
    compose.onNodeWithTag(MY_CHATS_STUB).assertDoesNotExist()
    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()
    compose.onNodeWithTag(Tab.MAP.tabTag).assertIsSelected()
    assertEquals(MapMode.QUESTS, mapMode.value)
  }

  // Switching back to the map restores its screens, so "My chats" left open there is closed too
  @Test
  fun exploreQuestsFromAnotherTabClosesMyChatsLeftOpenOnTheMap() {
    launchOnMap()
    openMyChats()
    compose.onNodeWithTag(Tab.PROFILE.tabTag).performClick()
    compose.waitForIdle()
    mapMode.value = MapMode.EXPLORERS
    onUiThread { navController.navigateToChat("a_b") }

    onUiThread { exploreQuests() }

    compose.onNodeWithTag(MY_CHATS_STUB).assertDoesNotExist()
    compose.onNodeWithTag(Tab.MAP.screenTag).assertIsDisplayed()
    assertEquals(MapMode.QUESTS, mapMode.value)
  }

  private companion object {
    const val MY_CHATS_STUB = "my_chats_stub"
    const val CHAT_STUB = "chat_stub"
  }
}
