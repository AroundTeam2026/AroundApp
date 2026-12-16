// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.app.Application
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [ChatViewModel.factory], [ReservationChatViewModel.factory], [venueChatFactory] and
 * [VenueMessagesViewModel.factory] build their ViewModel from the app's repositories. The main
 * dispatcher stays paused, so the ViewModel never starts and never queries the real Firestore (see
 * the completion factory's test).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ChatViewModelFactoryTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()

  @Before
  fun setUp() {
    Dispatchers.setMain(StandardTestDispatcher())
    // Another test in this process may have initialized the default app already
    if (FirebaseApp.getApps(app).isEmpty()) FirebaseApp.initializeApp(app)
    // Robolectric doesn't run the app's startup initializer, which sets WorkManager up
    WorkManagerTestInitHelper.initializeTestWorkManager(app)
  }

  @After fun tearDown() = Dispatchers.resetMain()

  @Test
  fun itBuildsTheViewModel() {
    val viewModel =
        ChatViewModel.factory(FirebaseAppContainer(app), "chat-1")
            .create(
                ChatViewModel::class.java,
                MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
            )

    assertEquals(ChatStatus.LOADING, viewModel.uiState.value.status)
  }

  @Test
  fun itBuildsTheVenueMessagesViewModel() {
    val viewModel =
        VenueMessagesViewModel.factory(FirebaseAppContainer(app))
            .create(
                VenueMessagesViewModel::class.java,
                MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
            )

    assertEquals(ChatStatus.LOADING, viewModel.uiState.value.status)
  }

  @Test
  fun itBuildsTheReservationChatsViewModel() {
    val viewModel =
        ReservationChatViewModel.factory(FirebaseAppContainer(app), RESERVATION_ID, Role.VENUE)
            .create(
                ReservationChatViewModel::class.java,
                MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
            )

    assertEquals(ChatStatus.LOADING, viewModel.uiState.value.status)
  }

  @Test
  fun itBuildsTheVenuesChatViewModel() {
    val viewModel =
        venueChatFactory(FirebaseAppContainer(app), RESERVATION_ID)
            .create(
                ReservationChatViewModel::class.java,
                MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
            )

    assertEquals(ChatStatus.LOADING, viewModel.uiState.value.status)
  }
}
