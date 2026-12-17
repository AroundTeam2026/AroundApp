// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial.flows

import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.distanceTo
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.sandbox.submitProof
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialEnd
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialRunner
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.ACCEPT_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUESTS
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUEST_CARD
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
class ExplorerFirstQuestTest {
  private val dispatcher = UnconfinedTestDispatcher()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private val origin = Location(46.52, 6.57)

  /** The flow's world, with each string resource read as its id. */
  private val world =
      SandboxWorld(
          now = { dispatcher.scheduler.currentTime },
          initial = ExplorerFirstQuest.scenario.build(origin, player = "ada") { "text $it" },
      )

  private val onScreen = MutableStateFlow(emptySet<TutorialTarget>())

  @Test
  fun itsWorldHoldsThePlayer_andOnePracticeQuestAtPracticeCafeJustNorthOfThem() {
    val player = world.state.value.users.single()
    val cafe = world.state.value.venues.single()
    val quest = world.state.value.quests.single()

    assertEquals("ada", player.uid)
    assertEquals(Role.EXPLORER, player.role)
    assertEquals("text ${R.string.tutorial_cafe_name}", cafe.name)
    // Inside the quest's radius, so the proof can be sent from where the user stands
    assertEquals(30.0, origin.distanceTo(cafe.location!!), 1.0)
    assertTrue(origin.distanceTo(cafe.location!!) < quest.radiusMeters)
    assertTrue(cafe.location!!.lat > origin.lat)
    assertEquals(cafe.id, quest.venueId)
    assertEquals(QuestStatus.ACTIVE, quest.status)
    assertEquals(ProofType.TEXT, quest.proofType)
    assertEquals(1, quest.minPartySize)
  }

  @Test
  fun thePracticeVenueApprovesTheBookingThenTheProof_andItEnds() =
      runTest(dispatcher) {
        val runner = TutorialRunner(ExplorerFirstQuest, world, onScreen)

        onScreen.value = setOf(NEARBY_QUEST_CARD)
        onScreen.value = setOf(ACCEPT_QUEST)
        val booking =
            world
                .book(
                    newPendingReservation(PRACTICE_QUEST_ID, PRACTICE_CAFE_ID, "Ada", 0L),
                    creatorUid = "ada",
                )
                .getOrThrow()
        assertEquals(4, runner.uiState.value.stepIndex)
        advanceTimeBy(1.5.seconds)
        runCurrent()
        assertEquals(5, runner.uiState.value.stepIndex)

        world.submitProof(booking, PRACTICE_CAFE_ID, "ada", Proof.Text("A latte")).getOrThrow()
        assertEquals(6, runner.uiState.value.stepIndex)
        assertFalse(runner.uiState.value.isComplete)
        advanceTimeBy(1.5.seconds)
        runCurrent()

        assertTrue(runner.uiState.value.isComplete)
        runner.finish()
        assertEquals(TutorialEnd.FINISHED, runner.uiState.value.ended)
      }

  @Test
  fun onTheMapItAsksToListTheQuestsNearby() =
      runTest(dispatcher) {
        val runner = TutorialRunner(ExplorerFirstQuest, world, onScreen)

        onScreen.value = setOf(NEARBY_QUESTS)

        assertEquals(1, runner.uiState.value.stepIndex)
        runner.leave()
      }

  @Test
  fun aQuestOpenedFromElsewhereSkipsTheMap() =
      runTest(dispatcher) {
        val runner = TutorialRunner(ExplorerFirstQuest, world, onScreen)

        onScreen.value = setOf(ACCEPT_QUEST)

        assertEquals(3, runner.uiState.value.stepIndex)
        runner.leave()
      }

  @Test
  fun bookingFromElsewhereSkipsToWaitingForTheVenue() =
      runTest(dispatcher) {
        val runner = TutorialRunner(ExplorerFirstQuest, world, onScreen)

        world
            .book(
                newPendingReservation(PRACTICE_QUEST_ID, PRACTICE_CAFE_ID, "Ada", 0L),
                creatorUid = "ada",
            )
            .getOrThrow()

        assertEquals(4, runner.uiState.value.stepIndex)
        runner.leave()
      }

  @Test
  fun acceptingFromTheNearbyCardSkipsOpeningTheQuest() =
      runTest(dispatcher) {
        val runner = TutorialRunner(ExplorerFirstQuest, world, onScreen)

        onScreen.value = setOf(NEARBY_QUEST_CARD)
        world
            .book(
                newPendingReservation(PRACTICE_QUEST_ID, PRACTICE_CAFE_ID, "Ada", slotStart = 0L),
                creatorUid = "ada",
            )
            .getOrThrow()

        assertEquals(4, runner.uiState.value.stepIndex)
        runner.leave()
      }
}
