// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the map's chat button (#736) and its badge counting the open chats. */
@RunWith(AndroidJUnit4::class)
class ChatsButtonTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var opens = 0

  private fun show(openCount: Int) {
    compose.setContent { AroundAppTheme { ChatsButton(MapChats(openCount) { opens++ }) } }
  }

  private fun badge() = compose.onNodeWithTag(C.Tag.MAP_CHATS_BADGE, useUnmergedTree = true)

  @Test
  fun theBadgeCountsTheOpenChatsAndTheButtonSaysSo() {
    show(2)

    badge().assertExists()
    compose
        .onNodeWithTag(C.Tag.MAP_CHATS_BUTTON)
        .assertContentDescriptionEquals(
            compose.activity.resources.getQuantityString(
                R.plurals.my_chats_button_description,
                2,
                2,
            )
        )
  }

  @Test
  fun withNoOpenChatTheButtonStaysWithoutABadge() {
    show(0)

    badge().assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.MAP_CHATS_BUTTON)
        .assertContentDescriptionEquals(compose.activity.getString(R.string.my_chats_title))
  }

  @Test
  fun theBadgeShowsTheCountUpToNineThenNinePlus() {
    assertEquals(listOf("1", "9", "9+", "9+"), listOf(1, 9, 10, 42).map(::badgeText))
  }

  @Test
  fun tappingItOpensMyChats() {
    show(1)

    compose.onNodeWithTag(C.Tag.MAP_CHATS_BUTTON).performClick()

    assertEquals(1, opens)
  }
}
