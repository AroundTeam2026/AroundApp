// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.OTHER_RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.model.reservation.completionId
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.reservation.withUnsent
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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

@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  /** The creation time the fake gives the next reservation; tests move it to order them. */
  private var now = START
  private val party = FakePartyRepository { now }
  private val reservations = FakeReservationRepository({ now }, party)
  private val listener = BreakableReservations(reservations)
  private val completions = FakeCompletionRepository { now }
  private val users = FakeUserRepository()
  private val connectivity = FakeConnectivityRepository()
  private val uploads = FakeProofUploadQueue()

  private val venues =
      FakeVenueRepository(
          listOf(
              testVenue(id = VENUE_ID, name = "Café Lumen", address = "Rue du Pont 1"),
              testVenue(id = BAKERY, name = "Boulangerie Soleil"),
          )
      )

  /**
   * The quests the overview listens to; a test changes one, as a venue's edit does, by updating
   * this.
   */
  private val quests =
      MutableStateFlow(
          mapOf(
              "fox" to testQuest(id = "fox", venueId = VENUE_ID, title = "Find the hidden fox"),
              "bread" to testQuest(id = "bread", venueId = BAKERY, title = "Bake with us"),
              "cake" to testQuest(id = "cake", venueId = VENUE_ID, title = "Taste the cake"),
          )
      )
  private val questRepository =
      ScriptedQuestRepository(observedQuest = { id -> quests.map { it[id] } })

  private val viewModel by lazy {
    OverviewViewModel(
        EXPLORER,
        listener,
        questRepository,
        venues,
        party,
        completions,
        users,
        connectivity,
        uploads,
    )
  }

  private val state
    get() = viewModel.uiState.value

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /**
   * Books [questId] at [venueId] as [creator], the explorer by default, with its slot at
   * [slotStart], and has [friends] join its party; returns its id.
   */
  private suspend fun book(
      questId: String,
      venueId: String = VENUE_ID,
      slotStart: Long = START,
      friends: List<String> = emptyList(),
      creator: String = EXPLORER,
  ): String {
    val id =
        reservations
            .createReservation(
                newPendingReservation(questId, venueId, TEST_EXPLORER_NAME, slotStart),
                creator,
            )
            .getOrThrow()
    friends.forEach { party.join(id, it).getOrThrow() }
    return id
  }

  private suspend fun answer(id: String, status: ReservationStatus) {
    reservations.updateStatus(id, status).getOrThrow()
  }

  /** Books [questId] at the café and has the venue approve it; returns its id. */
  private suspend fun approvedReservation(questId: String = "fox"): String =
      book(questId).also { answer(it, ReservationStatus.APPROVED) }

  /**
   * Sends the party's proof of the reservation [reservationId] as [sender], the explorer unless
   * given; returns the completion's id.
   */
  private suspend fun sendProof(reservationId: String, sender: String = EXPLORER): String =
      completions
          .submit(reservationId, VENUE_ID, sender, Proof.Text("By the window"))
          .getOrThrow()
          .let { completionId(reservationId) }

  /** Queues a photo proof of the reservation [reservationId], as one taken offline. */
  private suspend fun queue(reservationId: String) =
      uploads.enqueue(reservationId, VENUE_ID, EXPLORER, File("proof.jpg")).getOrThrow()

  private fun titles() = state.rows.map { it.questTitle }

  @Test fun startsLoading() = test { assertEquals(OverviewUiState(), state) }

  @Test
  fun withNoReservationsShowsAnEmptyList() = test {
    viewModel
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.LOADED), state)
  }

  @Test
  fun aPendingReservationShowsWithItsQuestAndVenue() = test {
    val id = book("fox", slotStart = START + HOUR)
    viewModel
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(
        listOf(
            OverviewRow(
                reservationId = id,
                questId = "fox",
                venueId = VENUE_ID,
                questTitle = "Find the hidden fox",
                reward = Reward.FreeItem("Coffee", specifics = null),
                venueName = "Café Lumen",
                address = "Rue du Pont 1",
                avatar = VenueAvatar.Initials("CL"),
                slotStart = START + HOUR,
                partySize = 1,
                status = OverviewRowStatus.WAITING,
            )
        ),
        state.rows,
    )
  }

  // Archiving hides a quest from explorers, not from those who already reserved it
  @Test
  fun aReservationOfAnArchivedQuestStillShowsItsQuest() = test {
    approvedReservation("fox")
    quests.update { it + ("fox" to it.getValue("fox").copy(status = QuestStatus.ARCHIVED)) }
    viewModel
    runCurrent()

    assertEquals(listOf("Find the hidden fox"), titles())
  }

  @Test
  fun anApprovedReservationShowsApproved() = test {
    answer(book("fox"), ReservationStatus.APPROVED)
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.APPROVED, state.rows.single().status)
  }

  @Test
  fun thePartySizeCountsEveryJoinedExplorer() = test {
    book("fox", friends = listOf("friend", "cousin"))
    viewModel
    runCurrent()

    assertEquals(3, state.rows.single().partySize)
  }

  @Test
  fun aFriendWhoWithdrawsLeavesThePartySize() = test {
    val id = book("fox", friends = listOf("friend", "cousin"))
    viewModel
    runCurrent()

    party.withdraw(id, "cousin").getOrThrow()
    runCurrent()

    assertEquals(2, state.rows.single().partySize)
  }

  @Test
  fun aReservationTheExplorerWithdrewFromLeavesTheList() = test {
    // The creator can't withdraw, so a friend creates the party and the explorer joins it
    val id = book("fox", friends = listOf(EXPLORER), creator = "friend")
    book("cake")
    viewModel
    runCurrent()

    party.withdraw(id, EXPLORER).getOrThrow()
    runCurrent()

    assertEquals(listOf("Taste the cake"), titles())
  }

  /** The party sizes are always all known; if one were missing, the explorer still counts. */
  @Test
  fun aPartyWithNoKnownSizeCountsJustTheExplorer() {
    val reservation =
        newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, START).copy(id = RESERVATION_ID)
    val quest = testQuest(id = "fox", venueId = VENUE_ID)

    val rows =
        overviewRows(
            listOf(reservation to quest),
            listOf(testVenue(id = VENUE_ID)),
            partySizes = emptyMap(),
            proofs = emptyMap(),
        )

    assertEquals(1, rows.single().partySize)
  }

  @Test
  fun rejectedAndCancelledReservationsAreLeftOut() = test {
    answer(book("fox"), ReservationStatus.REJECTED)
    answer(book("bread", venueId = BAKERY), ReservationStatus.CANCELLED)
    book("cake")
    viewModel
    runCurrent()

    assertEquals(listOf("Taste the cake"), titles())
  }

  @Test
  fun aReservationTheVenueRejectsLeavesTheList() = test {
    val id = book("fox")
    viewModel
    runCurrent()

    answer(id, ReservationStatus.REJECTED)
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.LOADED), state)
  }

  @Test
  fun aReservationTheVenueApprovesTurnsApproved() = test {
    val id = book("fox")
    viewModel
    runCurrent()

    answer(id, ReservationStatus.APPROVED)
    runCurrent()

    assertEquals(OverviewRowStatus.APPROVED, state.rows.single().status)
  }

  @Test
  fun aNewReservationJoinsTheList() = test {
    book("fox")
    viewModel
    runCurrent()

    book("bread", venueId = BAKERY, slotStart = START + HOUR)
    runCurrent()

    assertEquals(listOf("Find the hidden fox", "Bake with us"), titles())
    assertEquals("Boulangerie Soleil", state.rows[1].venueName)
  }

  @Test
  fun ordersBySoonestSlotFirst() = test {
    book("fox", slotStart = START + 2 * HOUR)
    book("bread", venueId = BAKERY, slotStart = START)
    book("cake", slotStart = START + HOUR)
    viewModel
    runCurrent()

    assertEquals(listOf("Bake with us", "Taste the cake", "Find the hidden fox"), titles())
  }

  @Test
  fun aTieOnTheSlotGoesToTheNewestReservation() = test {
    book("fox")
    now = START + 1
    book("cake")
    viewModel
    runCurrent()

    assertEquals(listOf("Taste the cake", "Find the hidden fox"), titles())
  }

  @Test
  fun aTieOnTheSlotAndCreationGoesToTheSmallestId() {
    val tied = newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, START)
    val first = tied.copy(id = RESERVATION_ID)
    val second = tied.copy(id = OTHER_RESERVATION_ID)

    // Given in reverse, so only the tie-break on the id puts them in order.
    assertEquals(listOf(first, second), activeReservations(listOf(second, first)))
  }

  @Test
  fun aReservationWhoseQuestIsGoneIsLeftOut() = test {
    quests.update { it - "fox" }
    book("fox")
    book("cake")
    viewModel
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(listOf("Taste the cake"), titles())
  }

  // A venue may edit a quest's title and reward after explorers reserved it (#907)
  @Test
  fun aVenuesEditToAReservedQuestUpdatesItsRow() = test {
    book("fox")
    viewModel
    runCurrent()

    val reward = Reward.FreeItem("Croissant", specifics = null)
    quests.update {
      it + ("fox" to it.getValue("fox").copy(title = "Find the fox at the bar", reward = reward))
    }
    runCurrent()

    assertEquals(listOf("Find the fox at the bar"), titles())
    assertEquals(listOf(reward), state.rows.map { it.reward })
  }

  @Test
  fun aReservedQuestDeletedWhileListeningLeavesTheList() = test {
    book("fox")
    book("cake", slotStart = START + HOUR)
    viewModel
    runCurrent()

    quests.update { it - "fox" }
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(listOf("Taste the cake"), titles())
  }

  @Test
  fun aChangeToAVenueUpdatesItsRows() = test {
    book("fox")
    book("cake", slotStart = START + HOUR)
    viewModel
    runCurrent()

    venues.setArea(
        VENUE_ID,
        Location(46.52, 6.63),
        radiusMeters = 50,
        address = "Place de la Gare 3",
    )
    runCurrent()

    assertEquals(listOf("Place de la Gare 3", "Place de la Gare 3"), state.rows.map { it.address })
  }

  @Test
  fun aReservationWhoseVenueIsGoneIsLeftOut() = test {
    quests.update {
      it + ("ghost" to testQuest(id = "ghost", venueId = "closed", title = "Haunt the hall"))
    }
    book("ghost", venueId = "closed")
    book("fox", slotStart = START + HOUR)
    viewModel
    runCurrent()

    assertEquals(listOf("Find the hidden fox"), titles())
  }

  @Test
  fun aFailingReservationListenerShowsFailed() = test {
    book("fox")
    listener.broken = true
    viewModel
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.FAILED), state)
  }

  @Test
  fun aFailingVenueListenerShowsFailed() = test {
    book("fox")
    val broken =
        object : VenueRepository by venues {
          override fun observeVenues(venueIds: Set<String>): Flow<List<Venue>> = flow {
            throw IOException("denied")
          }
        }
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            listener,
            questRepository,
            broken,
            party,
            completions,
            users,
            connectivity,
            uploads,
        )
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.FAILED), viewModel.uiState.value)
  }

  @Test
  fun aFailingPartyListenerShowsFailed() = test {
    book("fox")
    val broken =
        object : PartyRepository by party {
          override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = flow {
            throw IOException("denied")
          }
        }
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            listener,
            questRepository,
            venues,
            broken,
            completions,
            users,
            connectivity,
            uploads,
        )
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.FAILED), viewModel.uiState.value)
  }

  @Test
  fun aFailingCompletionListenerShowsFailed() = test {
    approvedReservation()
    val broken =
        object : CompletionRepository by completions {
          override fun observeForReservations(
              reservationIds: Collection<String>
          ): Flow<List<Completion>> = flow { throw IOException("denied") }
        }
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            listener,
            questRepository,
            venues,
            party,
            broken,
            users,
            connectivity,
            uploads,
        )
    runCurrent()

    assertEquals(OverviewUiState(status = OverviewStatus.FAILED), viewModel.uiState.value)
  }

  // Only an approved party has a proof, and the rules may refuse listening to the proof of a
  // party just joined, before the server has the membership
  @Test
  fun onlyApprovedReservationsListenToTheirProof() = test {
    val pending = book("fox")
    val approved = approvedReservation("cake")
    answer(book("bread", venueId = BAKERY), ReservationStatus.CANCELLED)
    val listened = mutableSetOf<String>()
    val recording =
        object : CompletionRepository by completions {
          override fun observeForReservations(
              reservationIds: Collection<String>
          ): Flow<List<Completion>> {
            listened += reservationIds
            return completions.observeForReservations(reservationIds)
          }
        }
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            listener,
            questRepository,
            venues,
            party,
            recording,
            users,
            connectivity,
            uploads,
        )
    runCurrent()

    assertEquals(
        setOf(pending, approved),
        viewModel.uiState.value.rows.map { it.reservationId }.toSet(),
    )
    assertEquals(setOf(approved), listened)
  }

  // The venue answers the proof while the tab is open, and the row follows
  @Test
  fun aSentProofShowsAsSentThenCompleted() = test {
    val id = approvedReservation()
    viewModel
    runCurrent()
    assertEquals(OverviewRowStatus.APPROVED, state.rows.single().status)

    val proof = sendProof(id)
    runCurrent()
    assertEquals(OverviewRowStatus.PROOF_SENT, state.rows.single().status)
    // Only an approved proof completes the quest, as of when it was sent (#739)
    assertNull(state.rows.single().completedAt)

    completions.approve(proof).getOrThrow()
    runCurrent()
    assertEquals(OverviewRowStatus.COMPLETED, state.rows.single().status)
    assertEquals(START, state.rows.single().completedAt)
  }

  // The Quests tab keeps what is still to do, the history what is done (#944)
  @Test
  fun aCompletedQuestLeavesTheActiveRowsForTheCompletedOnes() = test {
    val done = approvedReservation("fox")
    val todo = approvedReservation("cake")
    completions.approve(sendProof(done)).getOrThrow()
    viewModel
    runCurrent()

    assertEquals(listOf(todo), state.activeRows.map { it.reservationId })
    assertEquals(listOf(done), state.completedRows.map { it.reservationId })
  }

  // One proof stands for the whole party, so another member's counts as the explorer's
  @Test
  fun aProofSentByAnotherMemberShowsAsSentAndCannotBeCancelled() = test {
    sendProof(approvedReservation(), sender = "friend")
    viewModel
    runCurrent()

    val row = state.rows.single()
    assertEquals(OverviewRowStatus.PROOF_SENT, row.status)
    assertFalse(row.status.cancellable)
  }

  // As the Figma frame "Quests tab · Send new proof": "Proof sent by Lea"
  @Test
  fun aProofSentByAnotherMemberNamesThemAndFollowsARename() = test {
    users.createUser(User(FRIEND, "Lea", Role.EXPLORER, createdAt = 0L)).getOrThrow()
    sendProof(approvedReservation(), sender = FRIEND)
    viewModel
    runCurrent()
    assertEquals(ProofSender("Lea"), state.rows.single().proofSender)

    users.updateProfile(FRIEND, "Lea M.", pictureUrl = null).getOrThrow()
    runCurrent()
    assertEquals(ProofSender("Lea M."), state.rows.single().proofSender)
  }

  @Test
  fun theExplorersOwnProofNamesNoOne() = test {
    sendProof(approvedReservation())
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.PROOF_SENT, state.rows.single().status)
    assertNull(state.rows.single().proofSender)
  }

  // A profile only names the sender: one that can't be read leaves them unnamed, not the row failed
  @Test
  fun aSenderWithoutAProfileIsLeftUnnamed() = test {
    sendProof(approvedReservation(), sender = FRIEND)
    viewModel
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(ProofSender(null), state.rows.single().proofSender)
  }

  // A blank name would read "Proof sent by ", so it counts as no name
  @Test
  fun aSenderWithABlankNameIsLeftUnnamed() = test {
    users.createUser(User(FRIEND, " ", Role.EXPLORER, createdAt = 0L)).getOrThrow()
    sendProof(approvedReservation(), sender = FRIEND)
    viewModel
    runCurrent()

    assertEquals(ProofSender(null), state.rows.single().proofSender)
  }

  // The proof was written, but the server doesn't have it yet: not "Proof sent"
  @Test
  fun aProofTheServerHasntConfirmedIsWaitingToSendThenSent() = test {
    val unsent = MutableStateFlow(emptySet<String>())
    val id = approvedReservation()
    sendProof(id)
    val viewModel = viewModelWithUnsentProofs(unsent)
    runCurrent()
    assertEquals(OverviewRowStatus.PROOF_SENT, viewModel.uiState.value.rows.single().status)

    unsent.value = setOf(id)
    runCurrent()
    val sending = viewModel.uiState.value.rows.single().status
    assertEquals(OverviewRowStatus.SENDING, sending)
    // A proof the server doesn't have can't be replaced from here either
    assertFalse(sending.proofReplaceable)

    unsent.value = emptySet()
    runCurrent()
    assertEquals(OverviewRowStatus.PROOF_SENT, viewModel.uiState.value.rows.single().status)
  }

  /** The ViewModel, with the proofs of the reservations in [unsent] not confirmed by the server. */
  private fun viewModelWithUnsentProofs(unsent: Flow<Set<String>>) =
      OverviewViewModel(
          EXPLORER,
          listener,
          questRepository,
          venues,
          party,
          completions.withUnsent(unsent),
          users,
          connectivity,
          uploads,
      )

  // The Figma frame "Explorer quests · waiting to send": accepted offline, not on the server yet
  @Test
  fun aReservationTheServerHasntConfirmedIsWaitingToSend() = test {
    val unsent = MutableStateFlow(emptySet<String>())
    val id = book("fox")
    val viewModel = viewModelWithUnsent(unsent)
    runCurrent()
    assertEquals(OverviewRowStatus.WAITING, viewModel.uiState.value.rows.single().status)

    unsent.value = setOf(id)
    runCurrent()
    val sending = viewModel.uiState.value.rows.single().status
    assertEquals(OverviewRowStatus.SENDING, sending)
    // There is nothing on the server to cancel yet
    assertFalse(sending.cancellable)

    unsent.value = emptySet()
    runCurrent()
    assertEquals(OverviewRowStatus.WAITING, viewModel.uiState.value.rows.single().status)
  }

  /** The ViewModel, with the reservations in [unsent] listed as not confirmed by the server. */
  private fun viewModelWithUnsent(unsent: Flow<Set<String>>): OverviewViewModel {
    val unconfirmed = listener.withUnsent(unsent)
    return OverviewViewModel(
        EXPLORER,
        unconfirmed,
        questRepository,
        venues,
        party,
        completions,
        users,
        connectivity,
        uploads,
    )
  }

  // Joining offline: the rules refuse listening to the party until the server has the membership,
  // whose batch also writes the reservation, so the reservation shows a pending write until then
  @Test
  fun aPartyJoinedOfflineStaysLoadedAndShowsItsSizeOnceSent() = test {
    val unsent = MutableStateFlow(emptySet<String>())
    val id = book("fox", creator = FRIEND, friends = listOf(EXPLORER))
    unsent.value = setOf(id)
    val refusing =
        object : PartyRepository by party {
          override fun observeMembers(reservationId: String): Flow<List<PartyMember>> =
              if (reservationId in unsent.value) flow { throw IOException("denied") }
              else party.observeMembers(reservationId)
        }
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            listener.withUnsent(unsent),
            questRepository,
            venues,
            refusing,
            completions,
            users,
            connectivity,
            uploads,
        )
    runCurrent()
    assertEquals(OverviewStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(1, viewModel.uiState.value.rows.single().partySize)

    unsent.value = emptySet()
    runCurrent()
    assertEquals(OverviewStatus.LOADED, viewModel.uiState.value.status)
    assertEquals(2, viewModel.uiState.value.rows.single().partySize)
  }

  // A profile can take a while offline: the rows show at once, and name the sender once it arrives
  @Test
  fun theRowsDontWaitForTheSendersProfile() = test {
    val lea = MutableSharedFlow<User?>(extraBufferCapacity = 1)
    sendProof(approvedReservation(), sender = FRIEND)
    val viewModel = viewModelWithProfileOf(FRIEND, lea)
    runCurrent()
    assertEquals(OverviewRowStatus.PROOF_SENT, viewModel.uiState.value.rows.single().status)
    assertEquals(ProofSender(null), viewModel.uiState.value.rows.single().proofSender)

    lea.tryEmit(User(FRIEND, "Lea", Role.EXPLORER, createdAt = 0L))
    runCurrent()
    assertEquals(ProofSender("Lea"), viewModel.uiState.value.rows.single().proofSender)
  }

  // Waiting for the profile again after another proof mustn't drop the name already shown
  @Test
  fun aNamedSenderStaysNamedWhenTheProofsChange() = test {
    val lea = MutableSharedFlow<User?>(extraBufferCapacity = 1)
    val id = approvedReservation()
    val other = approvedReservation("cake")
    sendProof(id, sender = FRIEND)
    val viewModel = viewModelWithProfileOf(FRIEND, lea)
    runCurrent()
    lea.tryEmit(User(FRIEND, "Lea", Role.EXPLORER, createdAt = 0L))
    runCurrent()

    sendProof(other)
    runCurrent()

    val row = viewModel.uiState.value.rows.single { it.reservationId == id }
    assertEquals(ProofSender("Lea"), row.proofSender)
  }

  /**
   * The ViewModel, with the profile of [sender] coming only from [profile], which never replays.
   */
  private fun viewModelWithProfileOf(sender: String, profile: Flow<User?>): OverviewViewModel {
    val slow =
        object : UserRepository by users {
          override fun observeUser(uid: String): Flow<User?> =
              if (uid == sender) profile else users.observeUser(uid)
        }
    return OverviewViewModel(
        EXPLORER,
        listener,
        questRepository,
        venues,
        party,
        completions,
        slow,
        connectivity,
        uploads,
    )
  }

  // Every member sees the venue's answer to the party's proof, whoever sent it
  @Test
  fun theVenuesAnswerToAnotherMembersProofShows() = test {
    val proof = sendProof(approvedReservation(), sender = FRIEND)
    viewModel
    completions.reject(proof, "The fox isn't in the photo").getOrThrow()
    runCurrent()
    assertEquals(OverviewRowStatus.PROOF_REJECTED, state.rows.single().status)

    completions.approve(proof).getOrThrow()
    runCurrent()
    assertEquals(OverviewRowStatus.COMPLETED, state.rows.single().status)
  }

  @Test
  fun aRejectedProofShowsAsRejected() = test {
    val proof = sendProof(approvedReservation())
    completions.reject(proof, "The fox isn't in the photo").getOrThrow()
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.PROOF_REJECTED, state.rows.single().status)
  }

  // #414: a photo proof taken offline waits in the queue until it uploads and is sent
  @Test
  fun aQueuedProofWaitsToUploadUntilTheQueueNoLongerListsIt() = test {
    val id = approvedReservation()
    viewModel
    queue(id)
    runCurrent()
    assertEquals(OverviewRowStatus.UPLOAD_WAITING, state.rows.single().status)

    uploads.finish(id)
    sendProof(id)
    runCurrent()

    assertEquals(OverviewRowStatus.PROOF_SENT, state.rows.single().status)
  }

  // E.g. the upload failed for good: the queue drops it, and nothing was sent
  @Test
  fun aProofThatLeavesTheQueueUnsentLeavesTheRowApproved() = test {
    val id = approvedReservation()
    queue(id)
    viewModel
    runCurrent()
    assertEquals(OverviewRowStatus.UPLOAD_WAITING, state.rows.single().status)

    uploads.finish(id)
    runCurrent()

    assertEquals(OverviewRowStatus.APPROVED, state.rows.single().status)
  }

  // A new proof queued after a rejection is newer than the rejected one
  @Test
  fun aNewProofQueuedAfterARejectionWaitsToUpload() = test {
    val id = approvedReservation()
    completions.reject(sendProof(id), "The fox isn't in the photo").getOrThrow()
    queue(id)
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.UPLOAD_WAITING, state.rows.single().status)
  }

  // An approved proof ends the quest: a proof still queued can't change that
  @Test
  fun anApprovedProofStaysCompletedWhileAnotherIsQueued() = test {
    val id = approvedReservation()
    completions.approve(sendProof(id)).getOrThrow()
    queue(id)
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.COMPLETED, state.rows.single().status)
  }

  // #624: a queued photo that failed for good says so, instead of going back to "Approved"
  @Test
  fun aProofThatFailedForGoodIsNotSent() = test {
    val id = approvedReservation()
    queue(id)
    viewModel
    runCurrent()

    uploads.fail(id)
    runCurrent()

    val row = state.rows.single()
    assertEquals(OverviewRowStatus.PROOF_NOT_SENT, row.status)
    assertEquals(UploadFailure.RETRYABLE, row.proofFailure)
    assertTrue(row.status.cancellable)
    assertTrue(row.status.proofReplaceable)
  }

  // As a waiting one, a failed proof is newer than the one the venue rejected
  @Test
  fun aProofThatFailedAfterARejectionIsNotSent() = test {
    val id = approvedReservation()
    completions.reject(sendProof(id), "The fox isn't in the photo").getOrThrow()
    queue(id)
    uploads.fail(id, UploadFailure.PHOTO_MISSING)
    viewModel
    runCurrent()

    val row = state.rows.single()
    assertEquals(OverviewRowStatus.PROOF_NOT_SENT, row.status)
    assertEquals(UploadFailure.PHOTO_MISSING, row.proofFailure)
  }

  @Test
  fun anApprovedProofStaysCompletedWhileAnotherFailed() = test {
    val id = approvedReservation()
    completions.approve(sendProof(id)).getOrThrow()
    queue(id)
    uploads.fail(id)
    viewModel
    runCurrent()

    val row = state.rows.single()
    assertEquals(OverviewRowStatus.COMPLETED, row.status)
    assertNull(row.proofFailure)
  }

  @Test
  fun tryingAgainQueuesTheSameProofOnceAndTheRowWaitsToUpload() = test {
    val id = approvedReservation()
    queue(id)
    uploads.fail(id)
    viewModel
    runCurrent()

    viewModel.retryProof(id)
    // A double tap while the first is under way tries once
    viewModel.retryProof(id)
    assertEquals(ProofRetryStatus.RETRYING, state.proofRetryOf(id))
    runCurrent()

    assertEquals(2, uploads.queued.size)
    assertEquals(uploads.queued.first(), uploads.queued.last())
    assertEquals(OverviewRowStatus.UPLOAD_WAITING, state.rows.single().status)
    assertEquals(ProofRetryStatus.NONE, state.proofRetryOf(id))
  }

  @Test
  fun aRetryTheQueueRefusesSaysToSendANewProof() = test {
    val id = approvedReservation()
    queue(id)
    uploads.fail(id)
    viewModel
    runCurrent()
    uploads.forcedFailure = IOException("The photo is gone")

    viewModel.retryProof(id)
    runCurrent()

    assertEquals(OverviewRowStatus.PROOF_NOT_SENT, state.rows.single().status)
    assertEquals(ProofRetryStatus.FAILED, state.proofRetryOf(id))

    // A new proof clears it
    uploads.forcedFailure = null
    queue(id)
    runCurrent()
    assertEquals(OverviewRowStatus.UPLOAD_WAITING, state.rows.single().status)
    assertEquals(ProofRetryStatus.NONE, state.proofRetryOf(id))
  }

  @Test
  fun onlyARetryableFailureIsTriedAgain() = test {
    val id = approvedReservation()
    queue(id)
    uploads.fail(id, UploadFailure.REFUSED)
    val other = approvedReservation("cake")
    viewModel
    runCurrent()

    viewModel.retryProof(id)
    // Nor a row whose proof wasn't queued
    viewModel.retryProof(other)
    runCurrent()

    assertEquals(1, uploads.queued.size)
    assertEquals(ProofRetryStatus.NONE, state.proofRetryOf(id))
    assertEquals(ProofRetryStatus.NONE, state.proofRetryOf(other))
  }

  // A proof only changes the row of its own reservation
  @Test
  fun aProofOfAnotherReservationLeavesTheRowApproved() = test {
    val id = approvedReservation()
    val other = approvedReservation("cake")
    sendProof(other)
    viewModel
    runCurrent()

    assertEquals(OverviewRowStatus.APPROVED, state.rows.single { it.reservationId == id }.status)
  }

  // Offline, the overview may well fail to load: the hint must stay once it loads on retry
  @Test
  fun aFailureAndARetryKeepTheDeviceOffline() = test {
    book("fox")
    connectivity.online.value = false
    listener.broken = true
    viewModel
    advanceTimeBy(OFFLINE_HINT_DELAY_MS)
    runCurrent()
    assertEquals(OverviewUiState(status = OverviewStatus.FAILED, offline = true), state)

    listener.broken = false
    viewModel.retry()
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertTrue(state.offline)
  }

  @Test
  fun retryAfterAFailureLoadsAgain() = test {
    book("fox")
    listener.broken = true
    viewModel
    runCurrent()

    listener.broken = false
    viewModel.retry()
    assertEquals(OverviewUiState(), state)
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(listOf("Find the hidden fox"), titles())
  }

  @Test
  fun aFailingQuestListenerShowsFailedAndRetryListensAgain() = test {
    val listening = questRepository.observedQuest
    questRepository.observedQuest = { flow { throw IOException("offline") } }
    book("fox")
    viewModel
    runCurrent()
    assertEquals(OverviewUiState(status = OverviewStatus.FAILED), state)

    questRepository.observedQuest = listening
    viewModel.retry()
    runCurrent()

    assertEquals(listOf("Find the hidden fox"), titles())
  }

  @Test
  fun retryDoesNothingUnlessFailed() = test {
    viewModel
    runCurrent()
    listener.broken = true

    viewModel.retry()
    runCurrent()

    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(1, listener.collections)
  }

  private companion object {
    const val EXPLORER = "explorer"
    const val FRIEND = "friend"
    const val BAKERY = "bakery"
    const val START = 1_800_000_000_000L
    const val HOUR = 3_600_000L
  }
}
