// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.content.Context
import android.view.View
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.MAX_MESSAGE_LENGTH
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The reservation chat as the explorer sees it in Quest details (#872): who wrote each message and
 * the venue's tag, the empty, closed, loading, failed and offline chat, and the field.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReservationChatContentTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  private val now = Instant.parse("2026-12-09T09:30:00Z")
  private val clock = Clock.fixed(now, ZoneOffset.UTC)

  private var inputs = mutableListOf<String>()
  private var sends = 0
  private var retries = 0
  private var errorsShown = 0

  private fun message(
      id: String,
      text: String,
      sender: String?,
      mine: Boolean = false,
      fromVenue: Boolean = false,
  ) =
      ReservationChatMessageItem(
          id = id,
          text = text,
          sentAt = now.toEpochMilli() - 60_000,
          mine = mine,
          fromVenue = fromVenue,
          senderName = sender,
          senderPicture = null,
          pending = false,
      )

  private val venueMessage = message("1", "See you Friday!", "Café Lumière", fromVenue = true)
  private val friendMessage = message("2", "Great, see you all!", "Yusuf S.")
  private val myMessage = message("3", "Can we bring a 4th friend?", "Lena M.", mine = true)

  private fun show(
      state: ReservationChatUiState,
      offline: Boolean = false,
  ) {
    compose.setContent {
      AroundAppTheme {
        ReservationChatContent(
            state,
            onInputChange = { inputs += it },
            onSend = { sends++ },
            onRetry = { retries++ },
            onSendErrorShown = { errorsShown++ },
            clock = clock,
            offline = offline,
        )
      }
    }
  }

  private fun loaded(vararg messages: ReservationChatMessageItem, closed: Boolean = false) =
      ReservationChatUiState(
          status = ChatStatus.LOADED,
          messages = messages.toList(),
          venueName = "Café Lumière",
          timeLeft = if (closed) 0.hours else 12.hours,
          closesAt = now.toEpochMilli() + 12 * 3_600_000,
          closed = closed,
      )

  @Test
  fun everyMessageShowsItsText_andTheOthersShowTheirSenderNames() {
    show(loaded(venueMessage, friendMessage, myMessage))

    compose.onNodeWithText("See you Friday!").assertIsDisplayed()
    compose.onNodeWithText("Great, see you all!").assertIsDisplayed()
    compose.onNodeWithText("Can we bring a 4th friend?").assertIsDisplayed()
    compose.onNodeWithText("Café Lumière").assertIsDisplayed()
    compose.onNodeWithText("Yusuf S.").assertIsDisplayed()
    // My own messages carry no name
    compose.onAllNodesWithText("Lena M.").assertCountEquals(0)
  }

  // Teal in the M3 frames, unlike the explorers' chat
  @Test
  fun theSendersAvatarsAreTeal() {
    show(loaded(venueMessage))

    val avatar = compose.onAllNodesWithTag(C.Tag.CHAT_AVATAR_INITIALS)[0].captureToImage()
    assertEquals(
        AroundColors.Secondary.toArgb(),
        avatar.asAndroidBitmap().getPixel(avatar.width / 2, 2),
    )
  }

  @Test
  fun onlyTheVenuesMessagesCarryTheVenueTag() {
    show(loaded(venueMessage, friendMessage, myMessage))

    compose
        .onAllNodesWithText(context.getString(R.string.reservation_chat_venue_tag))
        .assertCountEquals(1)
  }

  @Test
  fun aSenderWhoseNameIsNotKnownIsCalledAnExplorer_andTheVenueTheVenue() {
    show(
        loaded(
                message("1", "Hello", null, fromVenue = true),
                message("2", "Hi", null),
            )
            .copy(venueName = null)
    )

    compose
        .onNodeWithText(context.getString(R.string.reservation_chat_unknown_venue))
        .assertIsDisplayed()
    compose
        .onNodeWithText(context.getString(R.string.dashboard_unknown_explorer))
        .assertIsDisplayed()
  }

  @Test
  fun aTooLongMessage_givesTheLimitAboveTheField() {
    show(loaded(venueMessage).copy(input = "a".repeat(MAX_MESSAGE_LENGTH + 1)))

    compose.onNodeWithTag(C.Tag.CHAT_TOO_LONG).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
  }

  @Test
  fun anOpenChat_hasTheFieldAndSendsWhatIsWritten() {
    show(loaded(venueMessage).copy(input = "On my way"))

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextReplacement("Hello")
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled().performClick()

    assertEquals(listOf("Hello"), inputs)
    assertEquals(1, sends)
    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertDoesNotExist()
  }

  @Test
  fun aClosedChat_staysReadable_butSaysItClosedInsteadOfTheField() {
    show(loaded(venueMessage, myMessage, closed = true))

    compose.onNodeWithText("See you Friday!").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).assertDoesNotExist()
  }

  // #1036: refused by the server after it waited to send
  @Test
  fun aMessageThatWasNotSent_saysSo() {
    show(loaded(myMessage.copy(notSent = true), closed = true))

    compose.onNodeWithText("Can we bring a 4th friend?").assertIsDisplayed()
    compose.onNodeWithText(context.getString(R.string.chat_not_sent)).assertIsDisplayed()
  }

  // #1069: the line kept saying people can chat here, above "This chat has closed"
  @Test
  fun theLineAboveTheMessages_saysTheExplorersClosedChatIsReadOnly() =
      assertApprovedLine(
          loaded(venueMessage, closed = true),
          context.getString(R.string.reservation_chat_read_only),
      )

  @Test
  fun theLineAboveTheMessages_saysTheVenuesClosedChatIsReadOnly() =
      assertApprovedLine(
          loaded(friendMessage, closed = true).copy(forVenue = true),
          context.getString(R.string.reservation_chat_read_only),
      )

  @Test
  fun theLineAboveTheMessages_saysTheExplorerCanChatWhileOpen() =
      assertApprovedLine(
          loaded(venueMessage),
          context.getString(R.string.reservation_chat_approved, "Café Lumière"),
      )

  @Test
  fun theLineAboveTheMessages_saysTheVenueCanChatWhileOpen() =
      assertApprovedLine(
          loaded(friendMessage).copy(forVenue = true),
          context.getString(R.string.venue_chat_approved),
      )

  private fun assertApprovedLine(state: ReservationChatUiState, expected: String) {
    show(state)

    compose.onNodeWithTag(C.Tag.RESERVATION_CHAT_APPROVED).assertTextEquals(expected)
  }

  @Test
  fun withoutMessages_itInvitesThePartyToSayHiToTheVenue() {
    show(loaded())

    compose.onNodeWithTag(C.Tag.CHAT_EMPTY).assertIsDisplayed()
    compose
        .onNodeWithText(context.getString(R.string.reservation_chat_empty_title, "Café Lumière"))
        .assertIsDisplayed()
  }

  // The venue reads the same chat (#874), so the lines written to the party speak to the venue
  @Test
  fun forTheVenue_theEmptyChatInvitesItToSayHiToTheParty() {
    show(loaded().copy(forVenue = true))

    compose.onNodeWithText(context.getString(R.string.venue_chat_empty_title)).assertIsDisplayed()
    compose
        .onAllNodesWithText(
            context.getString(R.string.reservation_chat_empty_title, "Café Lumière")
        )
        .assertCountEquals(0)
  }

  @Test
  fun aMessagesDayIsShownAboveIt() {
    show(loaded(venueMessage))

    compose.onNodeWithTag(C.Tag.CHAT_DAY).assertIsDisplayed()
  }

  @Test
  fun whileItLoads_aSpinnerShows_andNoField() {
    show(ReservationChatUiState(status = ChatStatus.LOADING))

    compose.onNodeWithTag(C.Tag.CHAT_LOADING).assertIsDisplayed()
  }

  @Test
  fun ifItCannotBeRead_itSaysSo_andTryAgainRetries() {
    show(ReservationChatUiState(status = ChatStatus.FAILED))

    compose.onNodeWithTag(C.Tag.CHAT_FAILED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_RETRY).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun offline_theSavedMessagesStayReadable_butTheFieldIsOffAndSaysSo() {
    show(loaded(venueMessage), offline = true)

    compose.onNodeWithText("See you Friday!").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
    compose.onNodeWithText(context.getString(R.string.offline_hint_title)).assertIsDisplayed()
  }

  @Test
  fun aFieldWithNothingWritten_cannotSend() {
    show(loaded(venueMessage))

    compose.onNodeWithTag(C.Tag.CHAT_INPUT).assertIsEnabled()
    compose.onNodeWithTag(C.Tag.CHAT_SEND).assertIsNotEnabled()
  }

  @Test
  fun aClosedChatWithoutMessages_saysItClosed_ratherThanInvitingToSayHi() {
    show(loaded(closed = true))

    compose.onNodeWithTag(C.Tag.CHAT_CLOSED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_EMPTY).assertDoesNotExist()
  }

  @Test
  fun aFailedSend_isSaidInASnackbar_thenMarkedShown() {
    show(loaded(venueMessage).copy(sendFailed = true))

    compose.onNodeWithText(context.getString(R.string.chat_send_failed)).assertIsDisplayed()
    assertEquals(0, errorsShown)

    // Once the snackbar has gone, the error is marked shown
    compose.mainClock.advanceTimeBy(SNACKBAR_SHORT_MS)
    compose.waitForIdle()

    assertEquals(1, errorsShown)
  }

  // The app resizes for the keyboard rather than panning, so the chat makes room for it itself
  @Test
  fun withTheKeyboardOpen_theFieldAndSendStayAboveIt() {
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      AroundAppTheme {
        ReservationChatContent(
            loaded(venueMessage),
            onInputChange = {},
            onSend = {},
            onRetry = {},
            onSendErrorShown = {},
            clock = clock,
            offline = false,
        )
      }
    }
    // As Android gives the window for a focused field
    val keyboard =
        WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD_HEIGHT_PX))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
    compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, keyboard) }

    val keyboardTop =
        compose.onRoot().getUnclippedBoundsInRoot().bottom -
            with(compose.density) { KEYBOARD_HEIGHT_PX.toDp() }
    for (tag in listOf(C.Tag.CHAT_INPUT, C.Tag.CHAT_SEND)) {
      val bottom = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().bottom
      assertTrue(
          "$tag ends at $bottom, under the keyboard's top at $keyboardTop",
          bottom <= keyboardTop,
      )
    }
  }

  private companion object {
    /** The keyboard's height, in pixels. */
    const val KEYBOARD_HEIGHT_PX = 600

    /** Longer than the short snackbar lasts */
    const val SNACKBAR_SHORT_MS = 5_000L
  }
}
