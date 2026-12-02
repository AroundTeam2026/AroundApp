// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the switch at the top of the map that picks between quests and explorers. */
@RunWith(AndroidJUnit4::class)
class MapModeSwitchTest {
  @get:Rule val compose = createComposeRule()

  private val picked = mutableListOf<MapMode>()
  private var mode by mutableStateOf(MapMode.QUESTS)

  private fun show() {
    compose.setContent { AroundAppTheme { MapModeSwitch(mode, onModeChange = { picked += it }) } }
  }

  @Test
  fun offersQuestsAndExplorers() {
    show()

    compose.onNodeWithText("Quests").assertIsDisplayed()
    compose.onNodeWithText("Explorers").assertIsDisplayed()
  }

  @Test
  fun marksTheCurrentModeAsSelected() {
    show()

    compose.onNodeWithTag(C.Tag.MAP_MODE_QUESTS).assertIsSelected()
    compose.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).assertIsNotSelected()
  }

  @Test
  fun followsTheModeItIsGiven() {
    show()

    mode = MapMode.EXPLORERS
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.MAP_MODE_QUESTS).assertIsNotSelected()
    compose.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).assertIsSelected()
  }

  @Test
  fun tappingExplorersAsksForExplorers() {
    show()

    compose.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).performClick()

    assertEquals(listOf(MapMode.EXPLORERS), picked)
  }

  @Test
  fun tappingQuestsAsksForQuests() {
    mode = MapMode.EXPLORERS
    show()

    compose.onNodeWithTag(C.Tag.MAP_MODE_QUESTS).performClick()

    assertEquals(listOf(MapMode.QUESTS), picked)
  }
}
