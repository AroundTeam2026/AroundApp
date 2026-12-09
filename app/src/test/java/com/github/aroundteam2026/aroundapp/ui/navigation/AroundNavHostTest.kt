// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests that [AroundNavHost] switches screens without animation (#855). */
@RunWith(AndroidJUnit4::class)
class AroundNavHostTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController

  /** Shows a host of two full-screen screens, on [FIRST]. */
  private fun launch() {
    composeTestRule.setContent {
      navController = rememberNavController()
      AroundNavHost(navController, startDestination = FIRST, Modifier.testTag(HOST)) {
        composable(FIRST) { Box(Modifier.fillMaxSize().testTag(FIRST)) }
        composable(SECOND) { Box(Modifier.fillMaxSize().testTag(SECOND)) }
      }
    }
  }

  // The library's default fades the screens over 700 ms, leaving the first one shown meanwhile.
  // Without it, the first one still lasts the few frames Compose takes to swap screens.
  @Test
  fun navigatingReplacesTheScreenAtOnce() {
    launch()
    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.runOnUiThread { navController.navigate(SECOND) }
    composeTestRule.mainClock.advanceTimeBy(SWAP_MILLIS)

    composeTestRule.onNodeWithTag(FIRST).assertDoesNotExist()
    composeTestRule.onNodeWithTag(SECOND).assertExists()
  }

  // The library's default shrinks the shown screen to 70% while the user swipes back
  @Test
  fun aBackSwipeDoesNotShrinkTheScreen() {
    launch()
    composeTestRule.runOnUiThread { navController.navigate(SECOND) }
    composeTestRule.waitForIdle()

    val dispatcher = composeTestRule.activity.onBackPressedDispatcher
    composeTestRule.runOnUiThread {
      dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
      dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
    }
    composeTestRule.waitForIdle()

    val host = composeTestRule.onNodeWithTag(HOST).getUnclippedBoundsInRoot()
    val screen = composeTestRule.onNodeWithTag(SECOND).getUnclippedBoundsInRoot()
    assertEquals(host, screen)
  }

  private companion object {
    const val HOST = "host"
    const val FIRST = "first"
    const val SECOND = "second"

    /** Long enough for Compose to swap screens, far shorter than the default 700 ms fade. */
    const val SWAP_MILLIS = 100L
  }
}
