// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial.flows

import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxQuestRepository
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.approveBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.approveProof
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialEnd
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialRunner
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.APPROVE_BOOKING
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.APPROVE_PROOF
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.CONFIRM_APPROVE_BOOKING
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEW_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.QUEST_TITLE
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VenueFirstQuestTest {
  private val dispatcher = UnconfinedTestDispatcher()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private val origin = Location(46.52, 6.57)

  /** The flow's world for the venue owner "owner", with each string resource read as its id. */
  private val world =
      SandboxWorld(
          now = { dispatcher.scheduler.currentTime },
          initial = VenueFirstQuest.scenario.build(origin, player = "owner") { "text $it" },
      )

  private val onScreen = MutableStateFlow(emptySet<TutorialTarget>())

  @Test
  fun thePlayerOwnsPracticeCafeWhereTheyAre_withNoQuestYet() {
    val cafe = world.state.value.venues.single()

    assertEquals("owner", cafe.id)
    assertEquals("text ${R.string.tutorial_cafe_name}", cafe.name)
    assertEquals(origin, cafe.location)
    assertTrue(world.state.value.quests.isEmpty())
    val leader = world.state.value.users.single()
    assertEquals(PRACTICE_LEADER_UID, leader.uid)
    assertEquals(Role.EXPLORER, leader.role)
  }

  @Test
  fun aPartyBooksThePublishedQuestThenSendsItsProof_andItEndsOnceTheVenueApprovesIt() =
      runTest(dispatcher) {
        val runner = TutorialRunner(VenueFirstQuest, world, onScreen)
        onScreen.value = setOf(NEW_QUEST)
        onScreen.value = setOf(QUEST_TITLE)

        SandboxQuestRepository(world).createQuest(textQuest()).getOrThrow()
        assertEquals(3, runner.uiState.value.stepIndex)
        advanceTimeBy(1.5.seconds)
        runCurrent()

        val booking = world.state.value.reservations.single()
        assertEquals(ReservationStatus.PENDING, booking.status)
        assertEquals(4, runner.uiState.value.stepIndex)

        onScreen.value = setOf(APPROVE_BOOKING)
        assertEquals(5, runner.uiState.value.stepIndex)
        // Approve asks first: its dialog opening moves on to confirming
        onScreen.value = setOf(CONFIRM_APPROVE_BOOKING)
        assertEquals(6, runner.uiState.value.stepIndex)
        world.approveBooking(booking.id).getOrThrow()
        assertEquals(7, runner.uiState.value.stepIndex)
        advanceTimeBy(1.5.seconds)
        runCurrent()

        val proof = world.state.value.completions.single()
        assertEquals(PRACTICE_LEADER_UID, proof.explorerUid)
        assertEquals(Proof.Text(PRACTICE_PARTY_ANSWER), proof.proof)
        assertEquals(8, runner.uiState.value.stepIndex)
        onScreen.value = setOf(APPROVE_PROOF)
        assertEquals(9, runner.uiState.value.stepIndex)
        assertFalse(runner.uiState.value.isComplete)
        world.approveProof(proof.id).getOrThrow()

        assertTrue(runner.uiState.value.isComplete)
        runner.finish()
        assertEquals(TutorialEnd.FINISHED, runner.uiState.value.ended)
      }

  @Test
  fun publishingAQuestFromElsewhereSkipsTheStepsBeforeIt() =
      runTest(dispatcher) {
        val runner = TutorialRunner(VenueFirstQuest, world, onScreen)

        SandboxQuestRepository(world).createQuest(textQuest()).getOrThrow()

        assertEquals(3, runner.uiState.value.stepIndex)
        runner.leave()
      }

  @Test
  fun onlyAnActiveTextQuestFinishesWritingTheQuest() =
      runTest(dispatcher) {
        val runner = TutorialRunner(VenueFirstQuest, world, onScreen)
        onScreen.value = setOf(QUEST_TITLE)

        SandboxQuestRepository(world).createQuest(testQuest(venueId = "owner")).getOrThrow()
        world
            .write { it.copy(quests = it.quests + textQuest().copy(status = QuestStatus.DRAFT)) }
            .getOrThrow()

        assertEquals(2, runner.uiState.value.stepIndex)
        runner.leave()
      }

  @Test
  fun answeringFromElsewhereSkipsTheDashboardAndTheProofsReview() =
      runTest(dispatcher) {
        val runner = TutorialRunner(VenueFirstQuest, world, onScreen)
        SandboxQuestRepository(world).createQuest(textQuest()).getOrThrow()
        advanceTimeBy(1.5.seconds)
        runCurrent()
        assertEquals(4, runner.uiState.value.stepIndex)

        world.approveBooking(world.state.value.reservations.single().id).getOrThrow()
        assertEquals(7, runner.uiState.value.stepIndex)
        advanceTimeBy(1.5.seconds)
        runCurrent()
        world.approveProof(world.state.value.completions.single().id).getOrThrow()

        assertTrue(runner.uiState.value.isComplete)
        runner.leave()
      }

  /** A quest of the player's café that asks for a text answer. */
  private fun textQuest() = testQuest(venueId = "owner", proofType = ProofType.TEXT)
}
