// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.HOUR
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.ME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.MINUTE
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.google.firebase.FirebaseApp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests what "My chats" (#736) shows in each state, and each of its buttons. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class MyChatsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()

  private val opened = mutableListOf<String>()
  private var backs = 0
  private var findExplorers = 0
  private var retries = 0

  private val state = mutableStateOf(MyChatsUiState())

  private fun show(state: MyChatsUiState) {
    this.state.value = state
    compose.setContent {
      AroundAppTheme {
        MyChatsContent(
            this.state.value,
            emptyMap(),
            onBack = { backs++ },
            onOpenChat = { opened += it },
            onFindExplorers = { findExplorers++ },
            onRetry = { retries++ },
        )
      }
    }
  }

  private fun loaded(vararg rows: MyChatRow) =
      MyChatsUiState(MyChatsStatus.LOADED, rows.toList(), NOW)

  private fun row(id: String, name: String?, closesIn: Long, lastMessage: String?) =
      MyChatRow(id, "uid-$id", name, null, NOW + closesIn, lastMessage)

  /** The node tagged [tag] on the row of [chatId], which merges its texts. */
  private fun inRow(chatId: String, tag: String) =
      compose.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag("${C.Tag.MY_CHATS_ROW}_$chatId")),
          useUnmergedTree = true,
      )

  private fun text(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

  private fun hoursLeft(hours: Int) = app.getString(R.string.my_chats_hours_left, hours)

  private fun minutesLeft(minutes: Int) = app.getString(R.string.my_chats_minutes_left, minutes)

  @Test
  fun eachRowShowsTheOtherExplorerTheTimeLeftAndTheNewestMessageAndOpensItsChat() {
    show(
        loaded(
            row("a", LENA_NAME, 23 * HOUR, "Let's go. I'll accept it and send you the party code."),
            // No name, no message yet, in the last hour
            row("b", null, 45 * MINUTE, null),
            row("c", "Tom K.", 20_000L, "Party code: B3X9 2L"),
        )
    )

    text(LENA_NAME).assertIsDisplayed()
    inRow("a", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals(hoursLeft(23))
    inRow("a", C.Tag.MY_CHATS_PREVIEW)
        .assertTextEquals("Let's go. I'll accept it and send you the party code.")
    text(app.getString(R.string.dashboard_unknown_explorer)).assertIsDisplayed()
    inRow("b", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals(minutesLeft(45))
    inRow("b", C.Tag.MY_CHATS_PREVIEW).assertDoesNotExist()
    // Never "0 min left" while it is still open
    inRow("c", C.Tag.MY_CHATS_TIME_LEFT).assertTextEquals(minutesLeft(1))
    // Each row says how long it has left, so no footer repeats it
    compose.onNodeWithText("Newest first", substring = true).assertDoesNotExist()

    compose.onNodeWithTag("${C.Tag.MY_CHATS_ROW}_c").performClick()
    compose.onNodeWithTag(C.Tag.MY_CHATS_BACK).performClick()
    assertEquals(listOf("c"), opened)
    assertEquals(1, backs)
  }

  @Test
  fun withNoOpenChatItSuggestsFindingExplorers() {
    show(loaded())

    text(app.getString(R.string.my_chats_empty_title)).assertIsDisplayed()
    text(app.getString(R.string.my_chats_empty_body, CHAT_DURATION.inWholeHours))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_LIST).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.MY_CHATS_FIND_EXPLORERS).performClick()

    assertEquals(1, findExplorers)
  }

  @Test
  fun itShowsOnlyASpinnerWhileLoadingAndATryAgainOnceItFailed() {
    show(MyChatsUiState())
    compose.onNodeWithTag(C.Tag.MY_CHATS_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_EMPTY).assertDoesNotExist()

    state.value = MyChatsUiState(MyChatsStatus.FAILED)
    text(app.getString(R.string.my_chats_load_failed)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.MY_CHATS_RETRY).performClick()

    assertEquals(1, retries)
  }

  // The screen as the app builds it: its ViewModel on fakes, with the other explorer's picture
  @Test
  fun theScreenShowsItsViewModelsChatsWithTheirPictures() {
    val png =
        ByteArrayOutputStream().also {
          Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
              .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    val pictures = FakeUserPictureRepository { png.toByteArray() }
    val chats = FakeDirectChatRepository { NOW }
    val users = FakeUserRepository()
    runBlocking {
      val location = pictures.upload(LENA, Uri.parse("content://photo")).getOrThrow()
      users.createUser(User(LENA, LENA_NAME, Role.EXPLORER, 0L, location))
      chats.startChat(ME, LENA).getOrThrow()
      // And one without a picture, which the screen has nothing to download for
      users.createUser(User("tom", "Tom K.", Role.EXPLORER, 0L))
      chats.startChat(ME, "tom").getOrThrow()
    }
    val viewModel = MyChatsViewModel(ME, chats, users, pictures, flowOf(NOW))
    compose.setContent { AroundAppTheme { MyChatsScreen(viewModel, {}, { opened += it }, {}) } }

    compose.waitUntil {
      compose.onAllNodesWithTag(C.Tag.CHAT_AVATAR_PICTURE, true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithText(LENA_NAME, useUnmergedTree = true).assertIsDisplayed()
    compose.onNodeWithText("Tom K.", useUnmergedTree = true).assertIsDisplayed()
  }

  // The factory reads the app's repositories; the paused main dispatcher keeps Firestore unqueried
  @Test
  fun theFactoryBuildsTheViewModel() {
    Dispatchers.setMain(StandardTestDispatcher())
    try {
      if (FirebaseApp.getApps(app).isEmpty()) FirebaseApp.initializeApp(app)
      val viewModel =
          MyChatsViewModel.factory(FirebaseAppContainer(app), ME)
              .create(
                  MyChatsViewModel::class.java,
                  MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
              )

      assertEquals(MyChatsStatus.LOADING, viewModel.uiState.value.status)
    } finally {
      Dispatchers.resetMain()
    }
  }
}
