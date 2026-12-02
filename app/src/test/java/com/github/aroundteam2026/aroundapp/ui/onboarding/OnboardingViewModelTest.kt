// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import com.github.aroundteam2026.aroundapp.model.onboarding.ALICE
import com.github.aroundteam2026.aroundapp.model.onboarding.BOB
import com.github.aroundteam2026.aroundapp.model.onboarding.FakeOnboardingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val store = FakeOnboardingStore()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  /** A ViewModel as when [uid] reaches home, once it has read whether they saw the pages. */
  private fun TestScope.launch(uid: String = ALICE): OnboardingViewModel {
    val model = OnboardingViewModel(store, uid)
    advanceUntilIdle()
    return model
  }

  @Test
  fun itShowsTheFirstTimeOnly() =
      runTest(dispatcher) {
        val first = launch()
        assertEquals(OnboardingStatus.SHOWING, first.state.value)

        first.finish()
        advanceUntilIdle()

        assertEquals(OnboardingStatus.DONE, first.state.value)
        assertTrue(ALICE in store.seen)
        assertEquals(OnboardingStatus.DONE, launch().state.value)
      }

  @Test
  fun anotherExplorerOnThePhoneStillSeesIt() =
      runTest(dispatcher) {
        launch(ALICE).finish()
        advanceUntilIdle()

        assertEquals(OnboardingStatus.SHOWING, launch(BOB).state.value)
      }

  @Test
  fun aFailedWriteStillOpensHome_andThePagesShowAgainNextLaunch() =
      runTest(dispatcher) {
        store.failWrites = true
        val model = launch()

        model.finish()
        advanceUntilIdle()

        assertEquals(OnboardingStatus.DONE, model.state.value)
        assertFalse(ALICE in store.seen)
        assertEquals(OnboardingStatus.SHOWING, launch().state.value)
      }

  @Test
  fun finishingBeforeTheCheckDoesNothing() =
      runTest(dispatcher) {
        val model = OnboardingViewModel(store, ALICE)

        model.finish()
        advanceUntilIdle()

        assertEquals(OnboardingStatus.SHOWING, model.state.value)
        assertFalse(ALICE in store.seen)
      }
}
