// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.HOUR
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.MINUTE
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.overview.SlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests what the venue's Messages (#873) shows in each state, and each of its buttons. */
@RunWith(AndroidJUnit4::class)
class VenueMessagesScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()

  private val opened = mutableListOf<String>()
  private var backs = 0
  private var retries = 0

  private val state = mutableStateOf(VenueMessagesUiState())

  /** The 24-hour clock and the US language, in UTC, whatever the machine is set to. */
  private val formats = SlotFormats(Locale.US, is24Hour = true, ZoneOffset.UTC)

  private fun show(state: VenueMessagesUiState, showOfflineBanner: Boolean = false) {
    this.state.value = state
    compose.setContent {
      AroundAppTheme {
        VenueMessagesContent(
            this.state.value,
            onBack = { backs++ },
            onOpenChat = { opened += it },
            onRetry = { retries++ },
            showOfflineBanner = showOfflineBanner,
            zone = ZoneOffset.UTC,
            formats = formats,
            modifier = Modifier,
        )
      }
    }
  }

  private fun loaded(vararg rows: VenueMessageRow, now: Long = NOW) =
      VenueMessagesUiState(ChatStatus.LOADED, rows.toList(), now)

  private fun row(
      id: String,
      leader: String? = LENA_NAME,
      quest: String? = "Find the hidden fox",
      message: String = "Hello",
      byVenue: Boolean = false,
      at: Long = NOW - HOUR,
  ) = VenueMessageRow(id, leader, null, null, quest, message, byVenue, at)

  /** The node tagged [tag] on the row of [id], which merges its texts. */
  private fun inRow(id: String, tag: String) =
      compose.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag("${C.Tag.VENUE_MESSAGES_ROW}_$id")),
          useUnmergedTree = true,
      )

  private fun text(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

  @Test
  fun eachRowShowsTheLeaderTheQuestAndTheNewestMessageAndOpensItsChat() {
    show(
        loaded(
            row("a", "Camille D.", "Find the hidden fox", "Can we bring a 4th friend?"),
            row(
                "b",
                "Nora B.",
                "Brunch for six",
                "We've kept the big table for you.",
                byVenue = true,
            ),
        )
    )

    text("Camille D.").assertIsDisplayed()
    inRow("a", C.Tag.VENUE_MESSAGES_QUEST).assertTextEquals("Find the hidden fox")
    inRow("a", C.Tag.VENUE_MESSAGES_PREVIEW).assertTextEquals("Can we bring a 4th friend?")
    text(app.getString(R.string.venue_messages_footer)).assertIsDisplayed()

    compose.onNodeWithTag("${C.Tag.VENUE_MESSAGES_ROW}_b").performClick()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_BACK).performClick()
    assertEquals(listOf("b"), opened)
    assertEquals(1, backs)
  }

  // The rows come in the order of the state: the newest message first, as the ViewModel gives them
  @Test
  fun rowsAreListedInTheOrderOfTheState() {
    show(loaded(row("newer", "Nora B."), row("older", "Camille D.")))

    val top = { name: String -> text(name).getUnclippedBoundsInRoot().top }
    assertTrue(top("Nora B.") < top("Camille D."))
  }

  @Test
  fun theVenuesOwnLastMessageComesAfterYouAndAnExplorersDoesNot() {
    show(
        loaded(
            row("mine", message = "We kept the table", byVenue = true),
            row("theirs", message = "Thanks!", byVenue = false),
        )
    )

    inRow("mine", C.Tag.VENUE_MESSAGES_PREVIEW)
        .assertTextEquals(app.getString(R.string.venue_messages_you, "We kept the table"))
    inRow("theirs", C.Tag.VENUE_MESSAGES_PREVIEW).assertTextEquals("Thanks!")
  }

  @Test
  fun aMissingLeaderOrQuestIsSaidSoRatherThanLeftBlank() {
    show(loaded(row("a", leader = null, quest = null)))

    text(app.getString(R.string.dashboard_unknown_explorer)).assertIsDisplayed()
    inRow("a", C.Tag.VENUE_MESSAGES_QUEST)
        .assertTextEquals(app.getString(R.string.dashboard_unknown_quest))
  }

  @Test
  fun theTimeIsTheHourTodayThenYesterdayThenTheDate() {
    // NOW is noon on Tuesday 1 December 2026, UTC
    show(
        loaded(
            row("today", at = NOW - 3 * HOUR),
            row("yesterday", at = NOW - DAY),
            row("older", at = NOW - 5 * DAY),
        )
    )

    inRow("today", C.Tag.VENUE_MESSAGES_TIME).assertTextEquals("09:00")
    inRow("yesterday", C.Tag.VENUE_MESSAGES_TIME)
        .assertTextEquals(app.getString(R.string.chat_yesterday))
    inRow("older", C.Tag.VENUE_MESSAGES_TIME).assertTextEquals("Thu, Nov 26")
  }

  // It is the calendar day that counts, not 24 hours: a minute after midnight, 23:59 is yesterday
  @Test
  fun theDayChangesAtMidnightNotTwentyFourHoursLater() {
    val midnight = NOW + NOW_TO_MIDNIGHT
    show(
        loaded(
            row("before", at = midnight - MINUTE),
            row("after", at = midnight),
            now = midnight + MINUTE,
        )
    )

    inRow("before", C.Tag.VENUE_MESSAGES_TIME)
        .assertTextEquals(app.getString(R.string.chat_yesterday))
    inRow("after", C.Tag.VENUE_MESSAGES_TIME).assertTextEquals("00:00")
  }

  @Test
  fun withNoOpenChatItSaysWhenOneShowsUp() {
    show(loaded())

    text(app.getString(R.string.my_chats_empty_title)).assertIsDisplayed()
    text(app.getString(R.string.venue_messages_empty_body)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_LIST).assertDoesNotExist()
  }

  @Test
  fun itShowsOnlyASpinnerWhileLoadingAndATryAgainOnceItFailed() {
    show(VenueMessagesUiState())
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_EMPTY).assertDoesNotExist()

    state.value = VenueMessagesUiState(ChatStatus.FAILED)
    text(app.getString(R.string.my_chats_load_failed)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_RETRY).performClick()

    assertEquals(1, retries)
  }

  // Offline, the saved chats still open: the banner sits above them, or above the empty state
  @Test
  fun offlineTheBannerSitsBelowTheHeaderAndAboveTheChats() {
    show(loaded(row("a")), showOfflineBanner = true)

    val banner = compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).getUnclippedBoundsInRoot()
    val list = compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_LIST).getUnclippedBoundsInRoot()
    val back = compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_BACK).getUnclippedBoundsInRoot()
    assertTrue(back.bottom <= banner.top)
    assertTrue(banner.bottom <= list.top)
    // Level with the card's edges, as the Dashboard's banner is with its rows
    assertEquals(list.left, banner.left)
    assertEquals(list.right, banner.right)
    compose.onNodeWithTag("${C.Tag.VENUE_MESSAGES_ROW}_a").performClick()
    assertEquals(listOf("a"), opened)
  }

  @Test
  fun offlineWithNoChatsTheBannerSitsAboveTheEmptyState() {
    show(loaded(), showOfflineBanner = true)

    val banner = compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).getUnclippedBoundsInRoot()
    val empty = compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_EMPTY).getUnclippedBoundsInRoot()
    assertTrue(banner.bottom <= empty.top)
  }

  @Test
  fun onlineThereIsNoBanner() {
    show(loaded(row("a")))

    compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).assertDoesNotExist()
  }

  // The modifier is optional: without one the screen still draws and keeps its tag
  @Test
  fun theContentDrawsWithoutAModifier() {
    compose.setContent {
      AroundAppTheme {
        VenueMessagesContent(loaded(row("a")), {}, {}, {}, false, ZoneOffset.UTC, formats)
      }
    }

    text(LENA_NAME).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_SCREEN).assertIsDisplayed()
  }

  // A new message in an open chat updates its row, whatever else stays as it was
  @Test
  fun aNewMessageUpdatesItsRowAndLeavesTheOthers() {
    show(loaded(row("a", message = "Hello"), row("b", "Nora B.", message = "Hi")))

    state.value = loaded(row("a", message = "Hello again"), row("b", "Nora B.", message = "Hi"))

    inRow("a", C.Tag.VENUE_MESSAGES_PREVIEW).assertTextEquals("Hello again")
    inRow("b", C.Tag.VENUE_MESSAGES_PREVIEW).assertTextEquals("Hi")
  }

  // The screen as the app builds it: its ViewModel on fakes
  @Test
  fun theScreenShowsItsViewModelsChats() {
    val viewModel = viewModelWithOneChat()
    compose.setContent {
      AroundAppTheme { VenueMessagesScreen(viewModel, onBack = {}, onOpenChat = { opened += it }) }
    }

    text(LENA_NAME).assertIsDisplayed()
    text("Fox").assertIsDisplayed()
    text("Hello from the party").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_MESSAGES_SCREEN).assertIsDisplayed()
  }

  @Test
  fun theScreenPlacesTheOfflineBannerItIsToldTo() {
    val viewModel = viewModelWithOneChat()
    compose.setContent {
      AroundAppTheme {
        VenueMessagesScreen(
            viewModel,
            onBack = {},
            onOpenChat = {},
            modifier = Modifier,
            showOfflineBanner = true,
        )
      }
    }

    compose.onNodeWithTag(C.Tag.OFFLINE_BANNER).assertIsDisplayed()
    text(LENA_NAME).assertIsDisplayed()
  }

  /** The ViewModel of the venue's Messages on fakes, with Lena's open chat saying hello. */
  private fun viewModelWithOneChat(): VenueMessagesViewModel {
    val users = FakeUserRepository()
    val reservations = FakeReservationRepository({ NOW })
    val chats = FakeReservationChatRepository(VENUE_ID) { NOW }
    runBlocking {
      users.createUser(User(LENA, LENA_NAME, Role.EXPLORER, 0L))
      val id =
          reservations
              .createReservation(approvedReservation().copy(questId = QUEST), LENA)
              .getOrThrow()
      reservations.updateStatus(id, ReservationStatus.APPROVED).getOrThrow()
      chats.putReservation(approvedReservation(id).copy(questId = QUEST, approvedAt = NOW))
      chats.currentUid = LENA
      chats.send(id, "Hello from the party")
    }
    return VenueMessagesViewModel(
        FakeAuthRepository(VENUE_ID),
        chats,
        reservations,
        FakeQuestRepository(initialQuests = listOf(testQuest(QUEST, VENUE_ID, title = "Fox"))),
        reservations.party,
        users,
        FakeUserPictureRepository(),
        flowOf(NOW),
    )
  }

  private companion object {
    const val QUEST = "fox"
    const val DAY = 24 * HOUR

    /** NOW is noon, so the next midnight is half a day away. */
    const val NOW_TO_MIDNIGHT = DAY / 2
  }
}
