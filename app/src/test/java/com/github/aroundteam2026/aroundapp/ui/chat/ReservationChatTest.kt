// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.ME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * [ReservationChat] wires [ReservationChatContent] to a real [ReservationChatViewModel] over the
 * fakes: what the venue wrote shows, and what the explorer writes is sent through the repository.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReservationChatTest {
  @get:Rule val compose = createComposeRule()

  private val reservations = FakeReservationRepository(now = { NOW })
  private val chats = FakeReservationChatRepository(ME, { NOW })
  private val reservationId = runBlocking {
    reservations.createReservation(approvedReservation(), ME).getOrThrow()
  }

  private fun viewModel(repository: ReservationChatRepository = chats) =
      ReservationChatViewModel(
          reservationId,
          Role.EXPLORER,
          FakeAuthRepository(ME),
          repository,
          reservations,
          reservations.party,
          FakeUserRepository(),
          FakeVenueRepository(listOf(testVenue(VENUE_ID, "Café Lumière"))),
          FakeQuestRepository(),
          FakeUserPictureRepository { byteArrayOf(1) },
          clock = { NOW },
      )

  @Test
  fun theMessagesOfTheViewModelShow_andWhatIsWrittenIsSentThroughIt() {
    runBlocking {
      reservations.updateStatus(reservationId, ReservationStatus.APPROVED).getOrThrow()
      chats.putReservation(reservations.observeForVenue(VENUE_ID).first().single())
      chats.currentUid = VENUE_ID
      chats.send(reservationId, "See you Friday!")
      chats.currentUid = ME
    }
    val viewModel = viewModel()
    compose.setContent {
      AroundAppTheme {
        ReservationChat(viewModel, clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC))
      }
    }
    compose.waitUntil { viewModel.uiState.value.status == ChatStatus.LOADED }

    compose.onNodeWithText("See you Friday!").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_INPUT).performTextReplacement("On my way")
    compose.onNodeWithTag(C.Tag.CHAT_SEND).performClick()
    compose.waitUntil { runBlocking { chats.observeMessages(reservationId).first() }.size == 2 }

    assertEquals(
        listOf("See you Friday!", "On my way"),
        runBlocking { chats.observeMessages(reservationId).first() }.map { it.text },
    )
  }

  @Test
  fun aChatThatCannotBeRead_isListenedToAgainWhenTryAgainIsTapped() {
    var listens = 0
    val failing =
        object : ReservationChatRepository by chats {
          override fun observeMessages(reservationId: String): Flow<List<ReservationChatMessage>> {
            listens++
            return flow { throw IOException("backend stopped the listener") }
          }
        }
    runBlocking {
      reservations.updateStatus(reservationId, ReservationStatus.APPROVED).getOrThrow()
      chats.putReservation(reservations.observeForVenue(VENUE_ID).first().single())
    }
    val viewModel = viewModel(failing)
    compose.setContent { AroundAppTheme { ReservationChat(viewModel, offline = false) } }
    compose.waitUntil { viewModel.uiState.value.status == ChatStatus.FAILED }
    compose.onNodeWithTag(C.Tag.CHAT_FAILED).assertIsDisplayed()
    assertEquals(1, listens)

    compose.onNodeWithTag(C.Tag.CHAT_RETRY).performClick()

    compose.waitUntil { listens == 2 }
  }

  @Test
  fun theRouteShowsTheChatOfItsReservation_onTheViewModelOfTheFactory() {
    runBlocking {
      reservations.updateStatus(reservationId, ReservationStatus.APPROVED).getOrThrow()
      chats.putReservation(reservations.observeForVenue(VENUE_ID).first().single())
      chats.currentUid = VENUE_ID
      chats.send(reservationId, "See you Friday!")
      chats.currentUid = ME
    }
    val viewModel = viewModel()
    compose.setContent {
      AroundAppTheme {
        ReservationChatRoute(reservationId, viewModelFactory { initializer { viewModel } })
      }
    }
    compose.waitUntil { viewModel.uiState.value.status == ChatStatus.LOADED }

    compose.onNodeWithText("See you Friday!").assertIsDisplayed()
  }

  @Test
  fun anotherReservation_getsAViewModelOfItsOwn() {
    var built = 0
    val factory = viewModelFactory {
      initializer {
        built++
        viewModel()
      }
    }
    var shown by mutableStateOf("reservation-a")
    compose.setContent { AroundAppTheme { ReservationChatRoute(shown, factory) } }
    compose.waitForIdle()
    assertEquals(1, built)

    shown = "reservation-b"
    compose.waitForIdle()

    assertEquals(2, built)
  }
}
