// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The chat's message field and send button, and the bar that replaces them once closed. */
@RunWith(AndroidJUnit4::class)
class ChatComposerTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  private var sends = 0

  /** Shows the composer holding [initial], which typing updates, with send enabled by [canSend]. */
  private fun showComposer(
      initial: String = "",
      canSend: (String) -> Boolean = { it.isNotBlank() },
  ) {
    compose.setContent {
      var text by remember { mutableStateOf(initial) }
      AroundAppTheme {
        ChatComposer(
            text = text,
            onTextChange = { text = it },
            canSend = canSend(text),
            onSend = { sends++ },
        )
      }
    }
  }

  @Test
  fun anEmptyField_showsTheHintAndCantSend() {
    showComposer()

    compose
        .onNodeWithText(context.getString(R.string.chat_message_hint), useUnmergedTree = true)
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
  }

  @Test
  fun typing_updatesTheFieldHidesTheHintAndEnablesSend() {
    showComposer()

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextInput("Coffee?")

    compose.onNodeWithText("Coffee?").assertIsDisplayed()
    compose
        .onNodeWithText(context.getString(R.string.chat_message_hint), useUnmergedTree = true)
        .assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled()
  }

  @Test
  fun tappingSend_callsOnSend() {
    showComposer(initial = "Coffee?")

    compose.onNodeWithContentDescription(context.getString(R.string.chat_send)).performClick()

    assertEquals(1, sends)
  }

  @Test
  fun tappingADisabledSend_doesNothing() {
    showComposer(initial = "Coffee?", canSend = { false })

    compose.onNodeWithTag(C.Tag.CHAT_SEND).performClick()

    assertEquals(0, sends)
  }

  @Test
  fun aTooLongMessage_givesTheLimitUntilItFits() {
    compose.setContent {
      var text by remember { mutableStateOf("a".repeat(MAX_MESSAGE_LENGTH + 1)) }
      val state = ChatUiState(status = ChatStatus.LOADED, input = text)
      AroundAppTheme {
        ChatComposer(
            text = text,
            onTextChange = { text = it },
            canSend = state.canSend,
            onSend = {},
            tooLong = state.inputTooLong,
        )
      }
    }
    val limit =
        context.resources.getQuantityString(
            R.plurals.chat_message_too_long,
            MAX_MESSAGE_LENGTH,
            MAX_MESSAGE_LENGTH,
        )

    compose.onNodeWithTag(C.Tag.CHAT_TOO_LONG).assertTextEquals(limit)
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextReplacement("a".repeat(MAX_MESSAGE_LENGTH))

    compose.onNodeWithTag(C.Tag.CHAT_TOO_LONG).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled()
  }

  @Test
  fun closedBar_saysTheChatHasClosed() {
    compose.setContent { AroundAppTheme { ChatClosedBar() } }

    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertIsDisplayed()
    compose.onNodeWithText(context.getString(R.string.chat_closed)).assertIsDisplayed()
  }
}
