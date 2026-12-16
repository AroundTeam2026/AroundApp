// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * [explorerChatFactory] builds the explorer's ViewModel on the app's repositories. The main
 * dispatcher stays paused, so the ViewModel never starts and never queries the real Firestore (see
 * [ChatViewModelFactoryTest]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExplorerChatFactoryTest {
  @get:Rule val compose = createComposeRule()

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
  fun itBuildsTheChatOfTheReservation_loadingUntilItIsRead() {
    compose.setContent {
      AroundAppTheme {
        ReservationChatRoute(
            "reservation-1",
            explorerChatFactory(FirebaseAppContainer(app), "reservation-1"),
        )
      }
    }

    compose.onNodeWithTag(C.Tag.CHAT_LOADING).assertIsDisplayed()
  }
}
