// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.chat.VenueChatsOnFakes.Companion.LENA_MESSAGE
import com.github.aroundteam2026.aroundapp.ui.chat.VenueChatsOnFakes.Companion.QUEST_TITLE
import com.github.aroundteam2026.aroundapp.ui.overview.SlotFormats
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Tests the venue's chat (#874): its header, with the quest and the party, and the chat under it,
 * on the ViewModel of a venue with one open chat ([VenueChatsOnFakes]).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VenueChatScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC)
  private var backs = 0

  /** Shows [state]'s header above a stand-in for the chat. */
  private fun showHeader(state: ReservationChatUiState) {
    compose.setContent {
      AroundAppTheme { VenueChatContent(state, { backs++ }, clock) { Text(CHAT) } }
    }
  }

  private fun loaded(questTitle: String? = QUEST_TITLE, slotStart: Long? = SLOT) =
      ReservationChatUiState(
          status = ChatStatus.LOADED,
          forVenue = true,
          questTitle = questTitle,
          leaderName = LENA_NAME,
          partySize = 3,
          slotStart = slotStart,
      )

  /** "<leader>’s party · <size> · <day>, <time>" for [SLOT], as the phone writes days and times. */
  private fun contextLine(leader: String, size: String): String {
    val formats =
        SlotFormats(Locale.getDefault(), DateFormat.is24HourFormat(context), ZoneOffset.UTC)
    return context.getString(
        R.string.venue_chat_context,
        leader,
        size,
        formats.day.format(Date(SLOT)),
        formats.time.format(Date(SLOT)),
    )
  }

  @Test
  fun theHeaderShowsTheQuest_thenTheLeaderThePartySizeAndTheSlot_aboveTheChat() {
    showHeader(loaded())

    compose.onNodeWithText(QUEST_TITLE).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.VENUE_CHAT_CONTEXT)
        .assertTextEquals(contextLine(LENA_NAME, "3 people"))
    compose.onNodeWithText(CHAT).assertIsDisplayed()
  }

  // The size of a party that can't be read is unknown, not 0 (#985)
  @Test
  fun withNobodyCountedInTheParty_theLineLeavesTheSizeOut() {
    showHeader(loaded().copy(partySize = 0))

    val formats =
        SlotFormats(Locale.getDefault(), DateFormat.is24HourFormat(context), ZoneOffset.UTC)
    compose
        .onNodeWithTag(C.Tag.VENUE_CHAT_CONTEXT)
        .assertTextEquals(
            context.getString(
                R.string.venue_chat_context_no_size,
                LENA_NAME,
                formats.day.format(Date(SLOT)),
                formats.time.format(Date(SLOT)),
            )
        )
  }

  @Test
  fun anUnknownLeaderIsAnExplorer() {
    showHeader(loaded().copy(leaderName = null, partySize = 1))

    compose
        .onNodeWithTag(C.Tag.VENUE_CHAT_CONTEXT)
        .assertTextEquals(
            contextLine(context.getString(R.string.dashboard_unknown_explorer), "1 person")
        )
  }

  @Test
  fun aQuestThatIsGoneIsSaidSo() {
    showHeader(loaded(questTitle = null))

    compose.onNodeWithText(context.getString(R.string.dashboard_unknown_quest)).assertIsDisplayed()
  }

  @Test
  fun beforeItLoads_theHeaderSaysNothingYet() {
    showHeader(ReservationChatUiState())

    compose.onNodeWithText(context.getString(R.string.dashboard_unknown_quest)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_CHAT_CONTEXT).assertDoesNotExist()
  }

  @Test
  fun theBackButtonClosesIt() {
    showHeader(loaded())

    compose.onNodeWithTag(C.Tag.VENUE_CHAT_BACK).performClick()

    assertEquals(1, backs)
  }

  // The screen as the app builds it, on the venue's ViewModel: the venue writes as itself
  @Test
  fun theScreenShowsTheChat_andWhatTheVenueSendsShowsAsItsOwn() {
    val fakes = VenueChatsOnFakes()
    compose.setContent {
      AroundAppTheme {
        VenueChatScreen(
            viewModel(factory = fakes.chat(fakes.reservationId)),
            onBack = {},
            clock = clock,
            offline = false,
        )
      }
    }

    compose.onNodeWithText(QUEST_TITLE).assertIsDisplayed()
    compose.onNodeWithText(LENA_MESSAGE).assertIsDisplayed()
    compose.onNodeWithText(context.getString(R.string.venue_chat_approved)).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextReplacement(REPLY)
    compose.onNodeWithTag(C.Tag.CHAT_SEND).performClick()

    compose.onNodeWithText(REPLY).assertIsDisplayed()
    // Its own messages carry no "Venue" tag: only the party's phones show one on them
    compose
        .onNodeWithText(context.getString(R.string.reservation_chat_venue_tag))
        .assertDoesNotExist()
  }

  private companion object {
    /** Friday 6 November 2026 at 10:30, UTC. */
    val SLOT = Instant.parse("2026-11-06T10:30:00Z").toEpochMilli()
    const val CHAT = "The chat"
    const val REPLY = "See you Friday!"
  }
}
