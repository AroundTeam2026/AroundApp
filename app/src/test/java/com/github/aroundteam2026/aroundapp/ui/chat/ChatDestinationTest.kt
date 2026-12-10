// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.Clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests [Chat], the screen the chat route shows, on the ViewModel it is given. */
@RunWith(AndroidJUnit4::class)
class ChatDestinationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var backs = 0

  private fun show(chatId: String) {
    val users = FakeUserRepository()
    val chats = FakeDirectChatRepository()
    runBlocking {
      users.createUser(User("lena", "Lena M.", Role.EXPLORER, 0L)).getOrThrow()
      chats.startChat("me", "lena").getOrThrow()
    }
    val factory = viewModelFactory {
      initializer {
        ChatViewModel(chatId, FakeAuthRepository("me"), chats, users, FakeUserPictureRepository())
      }
    }
    compose.setContent {
      AroundAppTheme { Chat(chatId, { backs++ }, {}, {}, factory, Clock.systemDefaultZone()) }
    }
    compose.waitForIdle()
  }

  @Test
  fun showsTheChatOfItsId() {
    show(directChatId("me", "lena"))

    compose.onNodeWithTag(C.Tag.CHAT_SCREEN).assertIsDisplayed()
  }

  @Test
  fun eachChatGetsItsOwnViewModel() {
    var made = 0
    val factory = viewModelFactory {
      initializer {
        made++
        ChatViewModel(
            directChatId("me", "lena"),
            FakeAuthRepository("me"),
            FakeDirectChatRepository(),
            FakeUserRepository(),
            FakeUserPictureRepository(),
        )
      }
    }
    var chatId by mutableStateOf("a")
    compose.setContent {
      AroundAppTheme { Chat(chatId, {}, {}, {}, factory, Clock.systemDefaultZone()) }
    }
    compose.waitForIdle()

    chatId = "b"
    compose.waitForIdle()

    assertEquals(2, made)
  }

  @Test
  fun theBackArrowClosesIt() {
    show(directChatId("me", "lena"))

    compose.onNodeWithTag(C.Tag.CHAT_BACK).performClick()

    assertEquals(1, backs)
  }
}
