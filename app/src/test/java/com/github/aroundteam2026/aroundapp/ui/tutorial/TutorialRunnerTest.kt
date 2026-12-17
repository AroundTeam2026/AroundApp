// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.lifecycle.viewmodel.MutableCreationExtras
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.adasBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.ACCEPT_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.MAP_TAB
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUEST_CARD
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TutorialRunnerTest {
  private val dispatcher = UnconfinedTestDispatcher()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private val sandbox =
      SandboxWorld(
          now = { dispatcher.scheduler.currentTime },
          initial = SandboxSnapshot(quests = listOf(testQuest())),
      )

  private val onScreen = MutableStateFlow(emptySet<TutorialTarget>())

  /** Open the map, open the quest, accept it; a venue approves bookings after [APPROVAL]. */
  private val flow =
      tutorial("test-flow", version = 1, role = Role.EXPLORER) {
        title(android.R.string.ok)
        actors { venueApprovesBookings(after = APPROVAL) }
        step(android.R.string.yes, MAP_TAB, perform = tap(MAP_TAB)) { NEARBY_QUEST_CARD in visible }
        step(android.R.string.no, NEARBY_QUEST_CARD, perform = tap(NEARBY_QUEST_CARD)) {
          ACCEPT_QUEST in visible
        }
        step(android.R.string.cancel, ACCEPT_QUEST, perform = tap(ACCEPT_QUEST)) {
          world.reservations.isNotEmpty()
        }
      }

  private fun runner() = TutorialRunner(flow, sandbox, onScreen)

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  private fun bookTheQuest(): String = sandbox.book(adasBooking(), creatorUid = "ada").getOrThrow()

  private fun statusOf(id: String) = sandbox.state.value.reservations.single { it.id == id }.status

  @Test
  fun itStartsOnTheFirstStep() = test {
    val ui = runner().uiState.value

    assertEquals(0, ui.stepIndex)
    assertEquals(3, ui.stepCount)
    assertSame(flow.steps[0], ui.step)
    assertFalse(ui.isComplete)
    assertNull(ui.ended)
  }

  @Test
  fun aStepWaitsForTheOneBeforeItEvenIfItsConditionHolds() = test {
    val runner = runner()

    onScreen.value = setOf(ACCEPT_QUEST)

    assertEquals(0, runner.uiState.value.stepIndex)
  }

  @Test
  fun everyStepWhoseConditionHoldsIsDoneInOrder() = test {
    val runner = runner()

    onScreen.value = setOf(NEARBY_QUEST_CARD, ACCEPT_QUEST)

    assertEquals(2, runner.uiState.value.stepIndex)
    assertSame(flow.steps[2], runner.uiState.value.step)
  }

  @Test
  fun aDoneStepStaysDoneWhenItsConditionStopsHolding() = test {
    val runner = runner()

    onScreen.value = setOf(NEARBY_QUEST_CARD)
    onScreen.value = emptySet()

    assertEquals(1, runner.uiState.value.stepIndex)
  }

  @Test
  fun aChangeInTheWorldDoesTheLastStep() = test {
    val runner = runner()
    onScreen.value = setOf(NEARBY_QUEST_CARD, ACCEPT_QUEST)

    bookTheQuest()

    val ui = runner.uiState.value
    assertEquals(3, ui.stepIndex)
    assertNull(ui.step)
    assertTrue(ui.isComplete)
    assertNull(ui.ended)
  }

  @Test
  fun leavingEndsTheTutorialAtAnyStepAndNoStepMovesAfter() = test {
    val runner = runner()

    runner.leave()
    onScreen.value = setOf(NEARBY_QUEST_CARD)

    assertEquals(TutorialEnd.LEFT, runner.uiState.value.ended)
    assertEquals(0, runner.uiState.value.stepIndex)
  }

  @Test
  fun finishingDoesNothingBeforeEveryStepIsDone() = test {
    val runner = runner()
    onScreen.value = setOf(NEARBY_QUEST_CARD, ACCEPT_QUEST)

    runner.finish()

    assertNull(runner.uiState.value.ended)
  }

  @Test
  fun finishingEndsADoneTutorialForGood() = test {
    val runner = runner()
    onScreen.value = setOf(NEARBY_QUEST_CARD, ACCEPT_QUEST)
    bookTheQuest()

    runner.finish()
    runner.leave()

    assertEquals(TutorialEnd.FINISHED, runner.uiState.value.ended)
  }

  @Test
  fun theActorsPlayOnTheRunnersClockWhileTheTutorialRuns() = test {
    runner()
    val booking = bookTheQuest()

    advanceTimeBy(APPROVAL)
    assertEquals(ReservationStatus.PENDING, statusOf(booking))
    runCurrent()

    assertEquals(ReservationStatus.APPROVED, statusOf(booking))
  }

  @Test
  fun leavingStopsTheActors() = test {
    val runner = runner()
    val booking = bookTheQuest()

    runner.leave()
    advanceTimeBy(APPROVAL * 2)

    assertEquals(ReservationStatus.PENDING, statusOf(booking))
  }

  @Test
  fun finishingStopsTheActors() = test {
    val runner = runner()
    onScreen.value = setOf(NEARBY_QUEST_CARD, ACCEPT_QUEST)
    val booking = bookTheQuest()

    runner.finish()
    advanceTimeBy(APPROVAL * 2)

    assertEquals(ReservationStatus.PENDING, statusOf(booking))
  }

  @Test
  fun theFactoryBuildsTheRunner() = test {
    val runner =
        TutorialRunner.factory(flow, sandbox, onScreen)
            .create(TutorialRunner::class.java, MutableCreationExtras())

    assertEquals(0, runner.uiState.value.stepIndex)
  }

  private companion object {
    val APPROVAL = 1.5.seconds
  }
}
