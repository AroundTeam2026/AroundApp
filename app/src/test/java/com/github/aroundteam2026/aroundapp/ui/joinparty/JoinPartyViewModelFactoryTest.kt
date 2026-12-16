// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.joinparty

import android.app.Application
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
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
 * [JoinPartyViewModel.factory] builds the ViewModel from the app's repositories, with the code a
 * tapped link gives (#742). The main dispatcher stays paused, so the lookup never starts and never
 * queries the real Firestore (see the chat factory's test).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class JoinPartyViewModelFactoryTest {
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

  private fun build(code: String?) =
      JoinPartyViewModel.factory(FirebaseAppContainer(app), JoinPartyOnFakes.EXPLORER, code)
          .create(
              JoinPartyViewModel::class.java,
              MutableCreationExtras().apply { set(APPLICATION_KEY, app) },
          )

  /** Bug: the factory drops the tapped code, so the link opens an empty field. */
  @Test
  fun itBuildsTheViewModelWithTheCodeFilledIn() {
    assertEquals(JoinPartyOnFakes.CODE, build(JoinPartyOnFakes.CODE).uiState.value.code)
  }

  @Test
  fun itBuildsTheViewModelWithAnEmptyFieldWithoutACode() {
    assertEquals("", build(code = null).uiState.value.code)
  }
}
