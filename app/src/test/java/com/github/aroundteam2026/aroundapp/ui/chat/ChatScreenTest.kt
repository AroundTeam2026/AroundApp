// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.ME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.overview.SlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The chat screen in each state, and what its buttons and field call. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatScreenTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val formats =
      SlotFormats(Locale.getDefault(), DateFormat.is24HourFormat(context), ZoneOffset.UTC)

  /** What the screen called, in order. */
  private val calls = mutableListOf<String>()
  private val actions =
      ChatActions(
          onBack = { calls += "back" },
          onExploreQuests = { calls += "explore" },
          onPartyCode = { calls += "party:$it" },
          onInputChange = { calls += "input:$it" },
          onSend = { calls += "send" },
          onRetry = { calls += "retry" },
          onSendErrorShown = { calls += "errorShown" },
      )

  private fun show(state: ChatUiState, offline: Boolean = false) {
    compose.setContent { AroundAppTheme { ChatContent(state, actions, CLOCK, offline) } }
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun timeOf(epochMillis: Long) = formats.time.format(Date(epochMillis))

  @Test
  fun whileLoading_itShowsASpinnerAndTheFieldCannotSend() {
    show(ChatUiState(status = ChatStatus.LOADING))

    compose.onNodeWithTag(C.Tag.CHAT_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_MESSAGES).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.CHAT_TIME_LEFT).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
  }

  @Test
  fun whenTheChatCannotBeRead_tryAgainRetries() {
    show(ChatUiState(status = ChatStatus.FAILED))

    compose.onNodeWithText(string(R.string.chat_load_failed)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_RETRY).performClick()

    assertEquals(listOf("retry"), calls)
  }

  @Test
  fun aTooLongMessage_givesTheLimitAboveTheField() {
    show(OPEN.copy(input = "a".repeat(MAX_MESSAGE_LENGTH + 1)))

    compose.onNodeWithTag(C.Tag.CHAT_TOO_LONG).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
  }

  @Test
  fun anOpenChat_showsWhoItIsWithHowLongItLastsAndTheMessages() {
    show(OPEN)

    compose.onNodeWithText(LENA_NAME).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.CHAT_TIME_LEFT)
        .assertTextIs(string(R.string.chat_closes_in_hours, 23))
    val until = string(R.string.chat_until_tomorrow, timeOf(OPEN.closesAt!!))
    compose
        .onNodeWithTag(C.Tag.CHAT_WINDOW)
        .assertTextIs(string(R.string.chat_window, LENA_NAME, 24, until))
    compose.onNodeWithText("Hi! I saw you're free too.").assertIsDisplayed()
    compose.onNodeWithText("Want to do a quest?").assertIsDisplayed()
    compose.onNodeWithText(timeOf(OPEN.messages.first().sentAt)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertDoesNotExist()
  }

  @Test
  fun inItsLastHour_theTimeLeftIsInMinutes_andNeverZero() {
    show(OPEN.copy(timeLeft = 45.minutes))
    compose
        .onNodeWithTag(C.Tag.CHAT_TIME_LEFT)
        .assertTextIs(string(R.string.chat_closes_in_minutes, 45))
  }

  @Test
  fun withSecondsLeft_itSaysOneMinute() {
    show(OPEN.copy(timeLeft = 20.seconds))
    compose
        .onNodeWithTag(C.Tag.CHAT_TIME_LEFT)
        .assertTextIs(string(R.string.chat_closes_in_minutes, 1))
  }

  @Test
  fun eachDayStartsWithItsDay_todayYesterdayOrADate() {
    val today = NOW - 1.hours.inWholeMilliseconds
    val yesterday = NOW - 20.hours.inWholeMilliseconds
    val earlier = NOW - 3 * 24.hours.inWholeMilliseconds
    show(
        OPEN.copy(
            messages =
                listOf(
                    message("1", earlier),
                    message("2", yesterday),
                    message("3", yesterday + 1_000),
                    message("4", today),
                )
        )
    )

    val days = compose.onAllNodesWithTag(C.Tag.CHAT_DAY).fetchSemanticsNodes()
    assertEquals(
        listOf(
            formats.day.format(Date(earlier)),
            string(R.string.chat_yesterday),
            string(R.string.overview_slot_today),
        ),
        days.map { it.text() },
    )
  }

  @Test
  fun aChatClosingLaterThanTomorrow_saysTheDate() {
    val closesAt = NOW + 2 * 24.hours.inWholeMilliseconds
    show(OPEN.copy(closesAt = closesAt))

    val until =
        string(R.string.chat_until_date, formats.day.format(Date(closesAt)), timeOf(closesAt))
    compose.onNodeWithText(string(R.string.chat_window, LENA_NAME, 24, until)).assertIsDisplayed()
  }

  @Test
  fun aChatClosingLaterToday_saysToday() {
    val closesAt = NOW + 1.hours.inWholeMilliseconds
    show(OPEN.copy(closesAt = closesAt))

    val until = string(R.string.chat_until_today, timeOf(closesAt))
    compose.onNodeWithText(string(R.string.chat_window, LENA_NAME, 24, until)).assertIsDisplayed()
  }

  @Test
  fun withoutTheirName_itSaysAnExplorerAndLeavesTheNameOut() {
    show(OPEN.copy(otherName = null))

    compose.onNodeWithText(string(R.string.dashboard_unknown_explorer)).assertIsDisplayed()
    val until = string(R.string.chat_until_tomorrow, timeOf(OPEN.closesAt!!))
    compose
        .onNodeWithTag(C.Tag.CHAT_WINDOW)
        .assertTextIs(string(R.string.chat_window_no_name, 24, until))
  }

  @Test
  fun anEmptyChat_saysHiAndUntilWhenTheyCanChat() {
    show(OPEN.copy(messages = emptyList()))

    compose.onNodeWithTag(C.Tag.CHAT_EMPTY).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.chat_empty_title, LENA_NAME)).assertIsDisplayed()
    val until = string(R.string.chat_until_tomorrow, timeOf(OPEN.closesAt!!))
    compose.onNodeWithText(string(R.string.chat_empty_body, until)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_MESSAGES).assertDoesNotExist()
  }

  // Before its closing time is read, the empty chat says hi without saying until when
  @Test
  fun anEmptyChatWithoutItsClosingTime_saysHiWithoutTheTime() {
    show(OPEN.copy(messages = emptyList(), closesAt = null))

    compose.onNodeWithText(string(R.string.chat_empty_title, LENA_NAME)).assertIsDisplayed()
    // The body's words after its time, whatever its copy and language
    val afterTheTime = string(R.string.chat_empty_body, "\u0000").substringAfter("\u0000")
    compose.onNodeWithText(afterTheTime, substring = true).assertDoesNotExist()
  }

  @Test
  fun anEmptyChatWithoutTheirName_justSaysHi() {
    show(OPEN.copy(messages = emptyList(), otherName = null))

    compose.onNodeWithText(string(R.string.chat_empty_title_no_name)).assertIsDisplayed()
  }

  @Test
  fun aClosedChat_saysWhenItClosedAndReplacesTheField() {
    val closedAt = NOW - 1.hours.inWholeMilliseconds
    show(OPEN.copy(closed = true, timeLeft = Duration.ZERO, closesAt = closedAt))

    compose.onNodeWithTag(C.Tag.CHAT_TIME_LEFT).assertTextIs(string(R.string.chat_closed_short))
    val closed = string(R.string.chat_until_today, timeOf(closedAt))
    compose
        .onNodeWithTag(C.Tag.CHAT_WINDOW)
        .assertTextIs(string(R.string.chat_window_closed, closed))
    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).assertDoesNotExist()
    compose.onNodeWithText("Want to do a quest?").assertIsDisplayed()
  }

  @Test
  fun aChatThatClosedYesterday_saysYesterday() {
    val closedAt = NOW - 24.hours.inWholeMilliseconds
    show(OPEN.copy(closed = true, timeLeft = Duration.ZERO, closesAt = closedAt))

    val closed = string(R.string.chat_until_yesterday, timeOf(closedAt))
    compose
        .onNodeWithTag(C.Tag.CHAT_WINDOW)
        .assertTextIs(string(R.string.chat_window_closed, closed))
  }

  @Test
  fun aClosedChatWithNoMessage_showsNoInvitationToSayHi() {
    show(OPEN.copy(messages = emptyList(), closed = true, timeLeft = Duration.ZERO))

    compose.onNodeWithTag(C.Tag.CHAT_EMPTY).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertIsDisplayed()
  }

  @Test
  fun exploreQuestsIsAlwaysThere_andCallsItsCallback() {
    var state by mutableStateOf(ChatUiState())
    compose.setContent { AroundAppTheme { ChatContent(state, actions, CLOCK, false) } }

    val failed = ChatUiState(status = ChatStatus.FAILED)
    for (shown in listOf(ChatUiState(), failed, OPEN, OPEN.copy(closed = true))) {
      state = shown
      compose.onNodeWithTag(C.Tag.CHAT_EXPLORE_QUESTS).assertIsDisplayed().performClick()
    }

    assertEquals(List(4) { "explore" }, calls)
  }

  @Test
  fun inPortrait_evenWithTheKeyboardOpen_exploreQuestsSitsBetweenTheMessagesAndTheField() {
    // The default window, a phone in portrait, with about the room its keyboard leaves
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.fillMaxWidth().height(PORTRAIT_KEYBOARD_HEIGHT)) {
          ChatContent(OPEN, actions, CLOCK, false)
        }
      }
    }

    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsDisplayed().assertHeightIsAtLeast(SEND_SIZE)
    val explore = bounds(C.Tag.CHAT_EXPLORE_QUESTS)
    assertTrue(explore.top >= bounds(C.Tag.CHAT_MESSAGES).bottom)
    assertTrue(explore.bottom <= bounds(C.Tag.CHAT_INPUT).top)
  }

  @Test
  // The window, a phone in landscape, is what makes it short: the Box is what its keyboard leaves
  @Config(qualifiers = "w800dp-h360dp")
  fun inLandscape_theFieldShowsWhatIsTyped_andExploreQuestsMovesToTheHeader() {
    var offline by mutableStateOf(false)
    var input by mutableStateOf("")
    val typing =
        ChatActions(
            actions.onBack,
            actions.onExploreQuests,
            actions.onPartyCode,
            onInputChange = { input = it },
            actions.onSend,
            actions.onRetry,
            actions.onSendErrorShown,
        )
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.fillMaxWidth().height(LANDSCAPE_KEYBOARD_HEIGHT)) {
          ChatContent(OPEN.copy(input = input), typing, CLOCK, offline)
        }
      }
    }

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextInput("Hi")

    // With and without the offline banner
    for (isOffline in listOf(false, true)) {
      offline = isOffline
      compose.onNodeWithTag(C.Tag.CHAT_INPUT).assert(hasText("Hi"))
      for (tag in listOf(C.Tag.CHAT_INPUT, C.Tag.CHAT_SEND)) {
        compose.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(SEND_SIZE)
      }
      compose.onNodeWithTag(C.Tag.CHAT_BACK).assertIsDisplayed()
      compose.onNodeWithTag(C.Tag.CHAT_EXPLORE_QUESTS).assertIsDisplayed()
      assertTrue(bounds(C.Tag.CHAT_EXPLORE_QUESTS).bottom <= bounds(C.Tag.CHAT_MESSAGES).top)
    }
  }

  @Test
  fun backCallsItsCallback() {
    show(OPEN)

    compose.onNodeWithTag(C.Tag.CHAT_BACK).performClick()

    assertEquals(listOf("back"), calls)
  }

  @Test
  fun typing_goesToItsCallback() {
    show(OPEN)

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextInput("See you there")

    assertEquals(listOf("input:See you there"), calls)
  }

  @Test
  fun aMessageThatCanBeSent_isSentByTheButton() {
    show(OPEN.copy(input = "See you there"))

    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled().performClick()

    assertEquals(listOf("send"), calls)
  }

  @Test
  fun offline_theBannerShowsAndMessagesCanStillBeWritten() {
    show(OPEN.copy(input = "Party code: K7Q2"), offline = true)

    compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled()
  }

  @Test
  fun online_thereIsNoOfflineBanner() {
    show(OPEN)

    compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).assertDoesNotExist()
  }

  @Test
  fun aMessageWaitingToSend_saysSo() {
    show(OPEN.copy(messages = OPEN.messages + message("p", NOW, mine = true, pending = true)))

    compose.onNodeWithText(string(R.string.waiting_to_send)).assertIsDisplayed()
  }

  @Test
  fun aFailedSend_isSaidInASnackbar_thenMarkedShown() {
    show(OPEN.copy(sendFailed = true))

    compose.onNodeWithText(string(R.string.chat_send_failed)).assertIsDisplayed()
    assertEquals(emptyList<String>(), calls)

    // Once the snackbar has gone, the error is marked shown
    compose.mainClock.advanceTimeBy(SNACKBAR_SHORT_MS)
    compose.waitForIdle()

    assertEquals(listOf("errorShown"), calls)
  }

  @Test
  fun aNewMessage_isScrolledTo() {
    val many = (1..30).map { message("$it", NOW - (31 - it) * 60_000L, text = "Message $it") }
    var state by mutableStateOf(OPEN.copy(messages = many))
    compose.setContent { AroundAppTheme { ChatContent(state, actions, CLOCK, false) } }
    compose.onNodeWithText("Message 30").assertIsDisplayed()

    state = state.copy(messages = many + message("31", NOW, text = "Message 31"))

    compose.onNodeWithText("Message 31").assertIsDisplayed()
  }

  @Test
  fun aPartyCodeTappedInAMessage_givesTheCodeAsStored() {
    show(OPEN.copy(messages = listOf(message("c", NOW - 60_000L, text = "Code: 7KQ M42"))))

    compose.onNodeWithTag(C.Tag.CHAT_BUBBLE).performFirstLinkClick()

    assertEquals(listOf("party:7KQM42"), calls)
  }

  @Test
  fun theScreen_sendsThroughItsViewModel() {
    val chats = FakeDirectChatRepository { NOW }
    val users = FakeUserRepository()
    val chatId = runBlocking {
      users.createUser(User(LENA, LENA_NAME, Role.EXPLORER, 0L)).getOrThrow()
      chats.startChat(ME, LENA).getOrThrow()
    }
    val viewModel =
        ChatViewModel(
            chatId,
            FakeAuthRepository(ME),
            chats,
            users,
            FakeUserPictureRepository(),
            clock = { NOW },
        )
    compose.setContent {
      AroundAppTheme {
        ChatScreen(
            viewModel,
            onBack = {},
            onExploreQuests = {},
            onPartyCode = {},
            CLOCK,
            showOfflineBanner = false,
        )
      }
    }

    compose.onNodeWithText(string(R.string.chat_empty_title, LENA_NAME)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextInput("Hi Lena")
    compose.onNodeWithTag(C.Tag.CHAT_SEND).performClick()

    // A bubble, not the draft still in the field: Send must have reached the view model
    val sent = hasTestTag(C.Tag.CHAT_BUBBLE) and hasText("Hi Lena")
    compose.waitUntil { compose.onAllNodes(sent).fetchSemanticsNodes().isNotEmpty() }
    val field = compose.onNodeWithTag(C.Tag.CHAT_INPUT).fetchSemanticsNode()
    assertEquals("", field.config[SemanticsProperties.EditableText].text)
    compose.onNodeWithTag(C.Tag.CHAT_EMPTY).assertDoesNotExist()
  }

  private fun bounds(tag: String): Rect =
      compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertTextIs(expected: String) {
    assertEquals(expected, fetchSemanticsNode().text())
  }

  private companion object {

    /** About the height a phone's keyboard leaves the chat in landscape (#917). */
    val LANDSCAPE_KEYBOARD_HEIGHT = 200.dp

    /** About the height a small phone's keyboard leaves the chat in portrait. */
    val PORTRAIT_KEYBOARD_HEIGHT = 300.dp

    /** Longer than a short snackbar stays. */
    const val SNACKBAR_SHORT_MS = 5_000L

    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC)

    fun message(
        id: String,
        sentAt: Long,
        mine: Boolean = false,
        pending: Boolean = false,
        text: String = "Message $id",
    ) = ChatMessageItem(id, text, sentAt, mine, pending)

    /** A chat with Lena that opened half an hour ago, with a message each. */
    val OPEN =
        ChatUiState(
            status = ChatStatus.LOADED,
            messages =
                listOf(
                    message("a", NOW - 20 * 60_000L, text = "Hi! I saw you're free too."),
                    message("b", NOW - 10 * 60_000L, mine = true, text = "Want to do a quest?"),
                ),
            otherName = LENA_NAME,
            timeLeft = CHAT_DURATION - 30.minutes,
            closesAt = NOW + (CHAT_DURATION - 30.minutes).inWholeMilliseconds,
        )
  }
}

/** The text of a node, its lines joined. */
private fun androidx.compose.ui.semantics.SemanticsNode.text(): String =
    config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
