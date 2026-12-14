// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.ui.overview.OneLine
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests that the pieces of a chat list apply the modifier they are given, to their outer layout.
 */
@RunWith(RobolectricTestRunner::class)
class ChatListTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun theHeaderAppliesItsModifier() {
    compose.setContent {
      AroundAppTheme {
        ChatListHeader(
            "Title",
            onBack = {},
            backTag = "back",
            modifier = Modifier.testTag("header"),
        )
      }
    }

    compose.onNodeWithTag("header").assertIsDisplayed()
    compose.onNodeWithTag("back").assertIsDisplayed()
  }

  @Test
  fun theListAppliesItsModifierAroundTheCardAndTheFooter() {
    compose.setContent {
      AroundAppTheme {
        ChatList("card", Modifier.testTag("list"), footer = "Newest first") { Text("A row") }
      }
    }

    compose.onNodeWithTag("list").assertIsDisplayed()
    compose.onNodeWithTag("card").assertIsDisplayed()
  }

  // A tag on the modifier would replace the line's own, so its width shows the modifier applied
  @Test
  fun aOneLineAppliesItsModifier() {
    compose.setContent {
      Column {
        OneLine("Text", "line", AroundTextStyles.Caption, Color.Black, Modifier.width(WIDTH))
      }
    }

    compose.onNodeWithTag("line").assertWidthIsEqualTo(WIDTH)
  }

  private companion object {
    val WIDTH = 123.dp
  }
}
