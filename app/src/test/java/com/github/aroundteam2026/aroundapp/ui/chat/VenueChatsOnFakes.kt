// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.LENA_NAME
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.NOW
import com.github.aroundteam2026.aroundapp.model.chat.ChatFixtures.approvedReservation
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.ui.dashboard.VenueDashboardViewModel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

/**
 * The venue [VENUE_ID], signed in, on in-memory repositories, with one open chat: [LENA]'s approved
 * reservation [reservationId] of the quest [QUEST_TITLE], where she said [LENA_MESSAGE]. Its
 * [dashboard], [messages] and [chat] are the app's own ViewModels on those repositories, at [NOW],
 * for tests of the screens and the navigation between them.
 */
class VenueChatsOnFakes {
  private val users = FakeUserRepository()
  private val reservations = FakeReservationRepository({ NOW })
  private val chats = FakeReservationChatRepository(VENUE_ID) { NOW }
  private val quests =
      FakeQuestRepository(
          initialQuests = listOf(testQuest(QUEST_ID, VENUE_ID, title = QUEST_TITLE))
      )

  val reservationId: String = runBlocking {
    users.createUser(User(LENA, LENA_NAME, Role.EXPLORER, 0L)).getOrThrow()
    val id =
        reservations
            .createReservation(
                approvedReservation().copy(questId = QUEST_ID, explorerName = LENA_NAME),
                LENA,
            )
            .getOrThrow()
    reservations.updateStatus(id, ReservationStatus.APPROVED).getOrThrow()
    chats.putReservation(approvedReservation(id).copy(questId = QUEST_ID, approvedAt = NOW))
    chats.currentUid = LENA
    chats.send(id, LENA_MESSAGE)
    chats.currentUid = VENUE_ID
    id
  }

  /** The venue's Messages. */
  fun messagesViewModel() =
      VenueMessagesViewModel(
          FakeAuthRepository(VENUE_ID),
          chats,
          reservations,
          quests,
          reservations.party,
          users,
          FakeUserPictureRepository(),
          flowOf(NOW),
      )

  /** Builds the venue's Messages, for screens that build their own ViewModel. */
  val messages: ViewModelProvider.Factory = viewModelFactory { initializer { messagesViewModel() } }

  /** Builds the venue's Dashboard, where [reservationId] is upcoming with its chat open. */
  val dashboard: ViewModelProvider.Factory = viewModelFactory {
    initializer {
      VenueDashboardViewModel(
          FakeAuthRepository(VENUE_ID),
          reservations,
          quests,
          FakeVenueRepository(listOf(testVenue(VENUE_ID, VENUE_NAME))),
          reservations.party,
          FakeCompletionRepository(),
          users,
          FakeUserPictureRepository(),
          FakeConnectivityRepository(),
          now = flowOf(NOW),
      )
    }
  }

  /** Builds the venue's chat of the reservation with the given id. */
  fun chat(reservationId: String): ViewModelProvider.Factory = viewModelFactory {
    initializer {
      ReservationChatViewModel(
          reservationId,
          Role.VENUE,
          FakeAuthRepository(VENUE_ID),
          chats,
          reservations,
          reservations.party,
          users,
          FakeVenueRepository(listOf(testVenue(VENUE_ID, VENUE_NAME))),
          quests,
          FakeUserPictureRepository(),
          clock = { NOW },
      )
    }
  }

  companion object {
    const val QUEST_ID = "fox"
    const val QUEST_TITLE = "Find the hidden fox"
    const val VENUE_NAME = "Café Lumière"
    const val LENA_MESSAGE = "Hello from the party"
  }
}
