// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests what "My chats" (#736) shows in each state, and each of its buttons. */
@RunWith(AndroidJUnit4::class)
class MyChatsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()

  private val opened = mutableListOf<String>()
  private var backs = 0
  private var findExplorers = 0
  private var retries = 0

  private fun show(state: MyChatsUiState, loaded: Map<String, ImageBitmap> = emptyMap()) {
    compose.setContent {
      AroundAppTheme {
        MyChatsContent(
            state,
            loaded,
            onBack = { backs++ },
            onOpenChat = { opened += it },
            onFindExplorers = { findExplorers++ },
            onRetry = { retries++ },
        )
      }
    }
  }

  private fun loaded(vararg rows: MyChatRow) =
      MyChatsUiState(status = MyChatsStatus.LOADED, rows = rows.toList(), now = NOW)

  private fun row(
      id: String = "chat-1",
      name: String? = "Lena M.",
      closesIn: Long = 23 * HOUR,
      lastMessage: String? = "Let's go. I'll accept it and send you the party code.",
  ) = MyChatRow(id, "uid-$id", name, null, NOW + closesIn, lastMessage)

  /** The node tagged [tag] on the row of [chatId], which merges its texts. */
  private fun inRow(chatId: String, tag: String) =
      compose.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag("${C.Tag.MY_CHATS_ROW}_$chatId")),
          useUnmergedTree = true,
      )

  @Test
  fun aRowShowsTheOtherExplorerTheTimeLeftAndTheNewestMessage() {
    show(loaded(row()))

    compose.onNodeWithText("Lena M.", useUnmergedTree = true).assertIsDisplayed()
    inRow("chat-1", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals("23 h left")
    inRow("chat-1", C.Tag.MY_CHATS_PREVIEW)
        .assertTextEquals("Let's go. I'll accept it and send you the party code.")
    compose
        .onNodeWithText(app.getString(R.string.my_chats_footer, CHAT_DURATION.inWholeHours))
        .assertIsDisplayed()
  }

  @Test
  fun inItsLastHourAChatCountsMinutesAndNeverZero() {
    show(loaded(row("a", closesIn = 45 * MINUTE), row("b", closesIn = 20_000L)))

    inRow("a", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals("45 min left")
    inRow("b", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals("1 min left")
  }

  @Test
  fun anExplorerWithoutANameAndAChatWithoutMessagesStillShow() {
    show(loaded(row(name = null, lastMessage = null)))

    compose
        .onNodeWithText(app.getString(R.string.dashboard_unknown_explorer), useUnmergedTree = true)
        .assertIsDisplayed()
    inRow("chat-1", C.Tag.MY_CHATS_PREVIEW).assertDoesNotExist()
  }

  @Test
  fun tappingARowOpensItsChat() {
    show(loaded(row("chat-1"), row("chat-2", name = "Tom K.")))

    compose.onNodeWithTag("${C.Tag.MY_CHATS_ROW}_chat-2").performClick()

    assertEquals(listOf("chat-2"), opened)
  }

  @Test
  fun theBackButtonClosesTheScreen() {
    show(loaded(row()))

    compose.onNodeWithTag(C.Tag.MY_CHATS_BACK).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun withNoOpenChatItSuggestsFindingExplorers() {
    show(loaded())

    compose.onNodeWithTag(C.Tag.MY_CHATS_EMPTY).assertIsDisplayed()
    compose.onNodeWithText(app.getString(R.string.my_chats_empty_title)).assertIsDisplayed()
    compose
        .onNodeWithText(app.getString(R.string.my_chats_empty_body, CHAT_DURATION.inWholeHours))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_LIST).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.MY_CHATS_FIND_EXPLORERS).performClick()

    assertEquals(1, findExplorers)
  }

  @Test
  fun whileLoadingItShowsOnlyTheSpinner() {
    show(MyChatsUiState())

    compose.onNodeWithTag(C.Tag.MY_CHATS_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_EMPTY).assertDoesNotExist()
  }

  @Test
  fun aFailureOffersToTryAgain() {
    show(MyChatsUiState(status = MyChatsStatus.FAILED))

    compose.onNodeWithText(app.getString(R.string.my_chats_load_failed)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_RETRY).performClick()

    assertEquals(1, retries)
  }

  private companion object {
    const val NOW = 1_800_000_000_000L
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
  }
}
