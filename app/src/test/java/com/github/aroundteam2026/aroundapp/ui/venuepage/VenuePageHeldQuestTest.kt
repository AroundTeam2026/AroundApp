// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.fakeRefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.rewardExpiringAt
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testUsers
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A quest the explorer holds stays on the venue's page once its reward expired or the venue
 * archived it, for them only (#904).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VenuePageHeldQuestTest {
  private val dispatcher = StandardTestDispatcher()
  /** The test's clock: [START] plus the virtual time the test has advanced. */
  private val clock = { START + dispatcher.scheduler.currentTime }

  private val expiring =
      testQuest(id = HELD, venueId = VENUE_ID, reward = rewardExpiringAt(START + EXPIRES_IN))
  private val quests =
      FakeQuestRepository(clock, listOf(expiring, testQuest(id = OTHER, venueId = VENUE_ID)))
  private val party = FakePartyRepository()
  private val reservations = FakeReservationRepository(party = party)

  private var questRepository: QuestRepository = quests
  private var reservationRepository: ReservationRepository = reservations

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /**
   * The page as [explorerUid] opens it, once loaded: at the details of [HELD] as from its card, or
   * at the list of quests if [arrivalQuestId] is null.
   */
  private fun TestScope.arrive(
      explorerUid: String = EXPLORER,
      arrivalQuestId: String? = HELD,
  ): VenuePageViewModel {
    val viewModel =
        VenuePageViewModel(
            VENUE_ID,
            FakeVenueRepository(listOf(testVenue(id = VENUE_ID))),
            questRepository,
            reservationRepository,
            testUsers(explorerUid),
            party,
            FakeCompletionRepository(),
            FakeConnectivityRepository(),
            FakeProofUploadQueue(),
            explorerUid,
            clock,
            arrivalQuestId = arrivalQuestId,
            refusedWrites = fakeRefusedWrites(),
        )
    runCurrent()
    return viewModel
  }

  /** Books [HELD] for [EXPLORER] and returns the reservation's id, approved if [approved]. */
  private suspend fun book(approved: Boolean): String {
    val id =
        reservations
            .createReservation(
                newPendingReservation(HELD, VENUE_ID, TEST_EXPLORER_NAME, START),
                EXPLORER,
            )
            .getOrThrow()
    if (approved) reservations.updateStatus(id, ReservationStatus.APPROVED).getOrThrow()
    return id
  }

  private suspend fun archive() {
    quests.updateQuest(expiring.copy(status = QuestStatus.ARCHIVED)).getOrThrow()
  }

  /** Makes reading a quest by its id fail while [fails] returns true. */
  private fun failReads(fails: () -> Boolean) {
    questRepository =
        object : QuestRepository by quests {
          override suspend fun getQuest(questId: String): Quest? =
              if (fails()) throw IOException("No quest") else quests.getQuest(questId)
        }
  }

  private fun VenuePageViewModel.ids() = uiState.value.quests.map { it.questId }.toSet()

  /** The details of [HELD] are open, as from its card, and offer to send the proof of [id]. */
  private fun assertOffersProof(viewModel: VenuePageViewModel, id: String) {
    val state = viewModel.uiState.value
    assertEquals(HELD, state.detailQuest?.questId)
    assertTrue(state.detailsLeaveThePage)
    assertFalse(state.arrivalMissed)
    assertEquals(id, state.completableReservationId)
  }

  @Test
  fun theDetailsOfAnApprovedQuestStayOpenWhenItsRewardExpires() = test {
    val id = book(approved = true)
    val viewModel = arrive()

    advanceTimeBy(EXPIRES_IN)
    runCurrent()

    assertOffersProof(viewModel, id)
  }

  // The archived quest leaves the active ones before it is read by its id
  @Test
  fun theDetailsOfAnApprovedQuestStayOpenWhileAndAfterItIsArchived() = test {
    val id = book(approved = true)
    val read = CompletableDeferred<Unit>()
    questRepository =
        object : QuestRepository by quests {
          override suspend fun getQuest(questId: String): Quest? {
            read.await()
            return quests.getQuest(questId)
          }
        }
    val viewModel = arrive()

    archive()
    runCurrent()
    assertOffersProof(viewModel, id)

    read.complete(Unit)
    runCurrent()
    assertOffersProof(viewModel, id)
    assertEquals(setOf(HELD, OTHER), viewModel.ids())
  }

  @Test
  fun theCardOfAnApprovedQuestOpensItsDetailsAfterItsRewardExpired() = test {
    val id = book(approved = true)
    advanceTimeBy(EXPIRES_IN)

    assertOffersProof(arrive(), id)
  }

  @Test
  fun theCardOfAPendingQuestOpensItsDetailsAfterItWasArchived() = test {
    book(approved = false)
    archive()

    val state = arrive().uiState.value

    assertEquals(HELD, state.detailQuest?.questId)
    assertFalse(state.arrivalMissed)
    assertEquals(AcceptStatus.ACCEPTED, state.acceptStatus)
    assertNull(state.completableReservationId)
  }

  @Test
  fun anotherExplorerDoesNotSeeAHeldQuestThatExpired() = test {
    book(approved = true)
    advanceTimeBy(EXPIRES_IN)

    val viewModel = arrive(STRANGER)

    assertEquals(setOf(OTHER), viewModel.ids())
    assertTrue(viewModel.uiState.value.arrivalMissed)
  }

  @Test
  fun anotherExplorerDoesNotSeeAHeldQuestThatWasArchived() = test {
    book(approved = true)
    archive()

    val viewModel = arrive(STRANGER)

    assertEquals(setOf(OTHER), viewModel.ids())
    assertTrue(viewModel.uiState.value.arrivalMissed)
  }

  // Otherwise the page would offer to accept a quest nobody can take any more
  @Test
  fun anArchivedQuestLeavesThePageOnceItsReservationIsCancelled() = test {
    val id = book(approved = true)
    archive()
    val viewModel = arrive()

    reservations.updateStatus(id, ReservationStatus.CANCELLED).getOrThrow()
    runCurrent()

    assertEquals(setOf(OTHER), viewModel.ids())
    assertNull(viewModel.uiState.value.detailQuestId)
  }

  @Test
  fun heldQuestsStayListedWhenTheReservationsFailLater() = test {
    book(approved = true)
    val fails = CompletableDeferred<Unit>()
    reservationRepository =
        object : ReservationRepository by reservations {
          override fun observeForExplorer(uid: String): Flow<List<Reservation>> =
              merge(
                  reservations.observeForExplorer(uid),
                  flow {
                    fails.await()
                    throw IOException("No reservations")
                  },
              )
        }
    archive()
    val viewModel = arrive()

    fails.complete(Unit)
    runCurrent()

    assertFalse(viewModel.uiState.value.acceptAvailable)
    assertEquals(HELD, viewModel.uiState.value.detailQuest?.questId)
  }

  @Test
  fun theQuestThePageArrivesAtFailsItUntilRetriedWhenItCannotBeRead() = test {
    book(approved = true)
    archive()
    var fails = true
    failReads { fails }
    val viewModel = arrive()
    assertEquals(VenuePageStatus.FAILED, viewModel.uiState.value.status)

    fails = false
    viewModel.onRetry()
    runCurrent()

    assertEquals(VenuePageStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(setOf(HELD, OTHER), viewModel.ids())
    assertEquals(HELD, viewModel.uiState.value.detailQuest?.questId)
  }

  // As offline, when the archived quest was never read on this phone
  @Test
  fun anotherHeldQuestThatCannotBeReadIsLeftOutUntilTheQuestsChange() = test {
    book(approved = true)
    archive()
    var fails = true
    failReads { fails }
    val viewModel = arrive(arrivalQuestId = null)
    assertEquals(VenuePageStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(setOf(OTHER), viewModel.ids())

    fails = false
    quests.updateQuest(testQuest(id = OTHER, venueId = VENUE_ID, title = "Renamed")).getOrThrow()
    runCurrent()

    assertEquals(setOf(HELD, OTHER), viewModel.ids())
  }

  // The first read never answers: the change cancels it and starts another
  @Test
  fun aHeldQuestIsReadAgainWhenTheQuestsChangeDuringItsRead() = test {
    book(approved = true)
    archive()
    var reads = 0
    questRepository =
        object : QuestRepository by quests {
          override suspend fun getQuest(questId: String): Quest? =
              if (++reads == 1) awaitCancellation() else quests.getQuest(questId)
        }
    val viewModel = arrive(arrivalQuestId = null)
    assertEquals(VenuePageStatus.LOADING, viewModel.uiState.value.status)

    quests.updateQuest(testQuest(id = OTHER, venueId = VENUE_ID, title = "Renamed")).getOrThrow()
    runCurrent()

    assertEquals(2, reads)
    assertEquals(VenuePageStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(setOf(HELD, OTHER), viewModel.ids())
  }

  // Leaving it out would close the details as if the quest were gone
  @Test
  fun openDetailsFailThePageWhenTheirArchivedQuestCannotBeRead() = test {
    book(approved = true)
    failReads { true }
    val viewModel = arrive(arrivalQuestId = null)
    viewModel.onQuestDetailsOpened(HELD)

    archive()
    runCurrent()

    assertEquals(VenuePageStatus.FAILED, viewModel.uiState.value.status)
  }

  @Test
  fun aHeldQuestThatNoLongerExistsIsLeftOut() = test {
    book(approved = true)
    questRepository = FakeQuestRepository(clock, listOf(testQuest(id = OTHER, venueId = VENUE_ID)))

    val viewModel = arrive()

    assertEquals(VenuePageStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(setOf(OTHER), viewModel.ids())
    assertTrue(viewModel.uiState.value.arrivalMissed)
  }

  private companion object {
    const val START = 1_000_000L
    /** How long after [START] the reward of [HELD] expires, in milliseconds. */
    const val EXPIRES_IN = 60_000L
    /** The quest [EXPLORER] books. */
    const val HELD = "held"
    /** A quest nobody booked, which always stays on the page. */
    const val OTHER = "other"
    const val EXPLORER = "explorer"
    const val STRANGER = "stranger"
  }
}
