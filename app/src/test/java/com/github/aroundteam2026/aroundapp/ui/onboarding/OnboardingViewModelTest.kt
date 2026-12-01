// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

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
  private fun TestScope.launch(uid: String = "alice"): OnboardingViewModel {
    val model = OnboardingViewModel(store, uid)
    advanceUntilIdle()
    return model
  }

  @Test
  fun itShowsTheFirstTimeOnly() =
      runTest(dispatcher) {
        val first = launch()
        assertEquals(Onboarding.INTRO, first.state.value)

        first.finish()
        advanceUntilIdle()

        assertEquals(Onboarding.DONE, first.state.value)
        assertTrue("alice" in store.seen)
        assertEquals(Onboarding.DONE, launch().state.value)
      }

  @Test
  fun anotherExplorerOnThePhoneStillSeesIt() =
      runTest(dispatcher) {
        launch("alice").finish()
        advanceUntilIdle()

        assertEquals(Onboarding.INTRO, launch("bob").state.value)
      }

  @Test
  fun aFailedWriteStillOpensHome_andThePagesShowAgainNextLaunch() =
      runTest(dispatcher) {
        store.failWrites = true
        val model = launch()

        model.finish()
        advanceUntilIdle()

        assertEquals(Onboarding.DONE, model.state.value)
        assertFalse("alice" in store.seen)
        assertEquals(Onboarding.INTRO, launch().state.value)
      }

  @Test
  fun thePracticeFollowsTheIntro_andEndingItRemembersTheOnboarding() =
      runTest(dispatcher) {
        val model = launch()

        model.startPractice()
        assertEquals(Onboarding.PRACTICE, model.state.value)

        model.finish()
        advanceUntilIdle()

        assertEquals(Onboarding.DONE, model.state.value)
        assertTrue("alice" in store.seen)
      }

  @Test
  fun thePracticeStartsOnlyFromTheIntro() =
      runTest(dispatcher) {
        store.seen += "alice"
        val model = launch()

        model.startPractice()

        assertEquals(Onboarding.DONE, model.state.value)
      }

  @Test
  fun finishingBeforeTheCheckDoesNothing() =
      runTest(dispatcher) {
        val model = OnboardingViewModel(store, "alice")

        model.finish()
        advanceUntilIdle()

        assertEquals(Onboarding.INTRO, model.state.value)
        assertFalse("alice" in store.seen)
      }
}
