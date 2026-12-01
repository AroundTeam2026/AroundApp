// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_TEXT_ANSWER_LENGTH
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.ACCEPT
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.BOOKED
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.CHECKING
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.DONE
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.FIND
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.PROOF
import com.github.aroundteam2026.aroundapp.ui.onboarding.ExplorerPracticeStep.SHARE
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageQuest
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExplorerPracticeViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val model by lazy { ExplorerPracticeViewModel(replyDelayMs = REPLY) }
  private val step
    get() = model.state.value.step

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  @Test
  fun aQuestGoesFromFindingItToItsReward_withTheVenueAnsweringAfterAMoment() =
      runTest(dispatcher) {
        assertEquals(FIND, step)
        model.open()
        assertEquals(ACCEPT, step)

        model.accept()
        assertEquals(BOOKED, step)
        advanceTimeBy(REPLY - 1)
        assertEquals(BOOKED, step)
        advanceUntilIdle()
        assertEquals(SHARE, step)

        model.startProof()
        model.answer("A pumpkin latte")
        model.send()
        assertEquals(CHECKING, step)
        advanceUntilIdle()
        assertEquals(DONE, step)
      }

  @Test
  fun aBlankAnswerIsntSent_andALongOneIsCut() =
      runTest(dispatcher) {
        reachTheProof()

        model.answer("  ")
        model.send()
        assertEquals(PROOF, step)

        model.answer("a".repeat(MAX_TEXT_ANSWER_LENGTH + 5))
        assertEquals(MAX_TEXT_ANSWER_LENGTH, model.state.value.answer.length)
      }

  @Test
  fun backLeavesTheProofForm_andThePageBeforeAccepting() =
      runTest(dispatcher) {
        reachTheProof()

        model.back()
        assertEquals(SHARE, step)

        model.cancel()
        assertEquals(ACCEPT, step)
        model.back()
        assertEquals(FIND, step)
      }

  @Test
  fun actionsOutOfTurnDoNothing() =
      runTest(dispatcher) {
        model.accept()
        model.startProof()
        model.answer("early")
        model.send()

        assertEquals(FIND, step)
        assertEquals("", model.state.value.answer)
      }

  @Test
  fun thePageShowsTheBooking_thenTheApproval_thenTheProof() {
    val booked = practicePage(BOOKED, QUEST, "Practice Café", "")
    assertEquals(mapOf(QUEST.questId to 1), booked.acceptedParties)
    assertNull(booked.completableReservationId)
    assertTrue(booked.partyCodes.isNotEmpty())

    val approved = practicePage(SHARE, QUEST, "Practice Café", "")
    assertEquals(approved.reservationIds[QUEST.questId], approved.completableReservationId)

    assertEquals(CompletionStatus.PENDING, practicePage(CHECKING, QUEST, "", "Hi").proof?.status)
    assertEquals(CompletionStatus.APPROVED, practicePage(DONE, QUEST, "", "Hi").proof?.status)
  }

  private fun TestScope.reachTheProof() {
    model.open()
    model.accept()
    advanceUntilIdle()
    model.startProof()
    assertEquals(PROOF, step)
  }

  private companion object {
    const val REPLY = 1_000L
    val QUEST =
        VenuePageQuest(
            questId = "q",
            title = "Ask for the special",
            description = "",
            requirements = "Type it",
            proofType = ProofType.TEXT,
            minPartySize = 1,
            reward = null,
        )
  }
}
