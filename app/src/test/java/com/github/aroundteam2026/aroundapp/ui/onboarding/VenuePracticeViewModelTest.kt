// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.APPROVED
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.BOOKED
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.CREATE
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.DONE
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.PROOF
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.PUBLISHED
import com.github.aroundteam2026.aroundapp.ui.onboarding.VenuePracticeStep.REVIEW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VenuePracticeViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val model by lazy {
    VenuePracticeViewModel("Come with friends", "Tell us the special", REPLY) { NOW }
  }
  private val state
    get() = model.state.value

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  @Test
  fun aQuestGoesFromWritingItToReviewingItsProof() =
      runTest(dispatcher) {
        publish()
        assertEquals(PUBLISHED, state.step)
        advanceTimeBy(REPLY - 1)
        assertEquals(PUBLISHED, state.step)
        advanceUntilIdle()
        assertEquals(BOOKED, state.step)
        assertEquals(NOW, state.bookedAt)

        model.approve()
        assertEquals(APPROVED, state.step)
        advanceUntilIdle()
        assertEquals(PROOF, state.step)

        model.openProof()
        assertEquals(REVIEW, state.step)
        model.back()
        assertEquals(PROOF, state.step)
        model.openProof()

        model.approveProof()
        assertEquals(DONE, state.step)
        assertNull(state.rejectReason)
      }

  @Test
  fun theFormStartsFilledIn_andPublishesOnlyOnceTheTitleIsTyped() =
      runTest(dispatcher) {
        assertEquals("Come with friends", state.description)
        assertFalse(state.canPublish)

        model.publish()
        assertEquals(CREATE, state.step)

        model.title("Free coffee for the special")
        assertTrue(state.canPublish)
      }

  @Test
  fun decliningOnlySaysToApprove() =
      runTest(dispatcher) {
        reachTheBooking()

        model.decline()

        assertEquals(BOOKED, state.step)
        assertTrue(state.declined)
      }

  @Test
  fun aProofIsRejectedWithItsReason_neverWithoutOne() =
      runTest(dispatcher) {
        reachTheBooking()
        model.approve()
        advanceUntilIdle()
        model.openProof()

        model.rejectProof(" ")
        assertEquals(REVIEW, state.step)

        model.rejectProof("Not the special")
        assertEquals(DONE, state.step)
        assertEquals("Not the special", state.rejectReason)
      }

  @Test
  fun theFormIsLockedOncePublished() =
      runTest(dispatcher) {
        publish()

        model.title("Changed")

        assertEquals("Free coffee", state.title)
      }

  private fun publish() {
    model.title("Free coffee")
    model.publish()
  }

  private fun TestScope.reachTheBooking() {
    publish()
    advanceUntilIdle()
    assertEquals(BOOKED, state.step)
  }

  private companion object {
    const val REPLY = 1_000L
    const val NOW = 1_700_000_000_000L
  }
}
