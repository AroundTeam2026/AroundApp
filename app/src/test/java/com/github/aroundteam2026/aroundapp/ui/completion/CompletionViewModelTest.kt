// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.net.Uri
import androidx.core.net.toFile
import androidx.lifecycle.ViewModelStore
import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.photo.PhotoTooBigException
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_TEXT_ANSWER_LENGTH
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.UploadFailure
import com.github.aroundteam2026.aroundapp.model.reservation.completionId
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.reservation.withUnsent
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.SaveState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The ViewModel of the completion screen, on fakes of every repository it reads or writes. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CompletionViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  private val party = FakePartyRepository { NOW }
  private val reservations = FakeReservationRepository({ NOW }, party)
  private val listener = BreakableReservations(reservations)
  private val quests =
      FakeQuestRepository(
          { NOW },
          listOf(
              testQuest(
                  id = "fox",
                  venueId = VENUE_ID,
                  title = "Find the fox",
                  proofType = ProofType.TEXT,
              ),
              testQuest(
                  id = "photo",
                  venueId = VENUE_ID,
                  title = "Snap the owl",
                  proofType = ProofType.PHOTO,
              ),
              testQuest(id = "short-radius", venueId = VENUE_ID, proofType = ProofType.TEXT)
                  .copy(radiusMeters = 20),
              testQuest(
                  id = "away",
                  venueId = VENUE_ID,
                  location = AWAY,
                  proofType = ProofType.TEXT,
              ),
          ),
      )
  private val questRepository = GatedQuests(quests)
  private val fakeCompletions = FakeCompletionRepository { NOW }
  private val completions = GatedCompletions(fakeCompletions)
  private val photos = FakeProofPhotoRepository()
  private var photoRepository: ProofPhotoRepository = photos
  private var venues = FakeVenueRepository(listOf(testVenue(id = VENUE_ID)))
  private val locations = FakeLocationRepository(VENUE_LOCATION)
  private val connectivity = FakeConnectivityRepository()
  private var connectivityRepository: ConnectivityRepository = connectivity
  private val discarded = mutableListOf<Uri>()
  /** Shrinks a taken or picked photo, as PhotoFiles would: into [PHOTO] by default. */
  private var shrink: suspend (Uri) -> Uri = { PHOTO }
  private val queue = FakeProofUploadQueue()

  /** The copies each stale-photo cleanup was told to keep. */
  private val keptOnCleanup = mutableListOf<Set<File>>()

  /** The reservations whose proof the server hasn't confirmed yet. */
  private val unsent = MutableStateFlow(emptySet<String>())

  private val viewModel by lazy {
    CompletionViewModel(
        reservationId,
        EXPLORER,
        listener,
        questRepository,
        venues,
        locations,
        completions.withUnsent(unsent),
        photoRepository,
        connectivityRepository,
        queue,
        discardPhoto = { discarded.add(it) },
        discardStalePhotos = {
          keptOnCleanup += it
          0
        },
        shrinkPhoto = { shrink(it) },
    )
  }

  private val state
    get() = viewModel.uiState.value

  private lateinit var reservationId: String

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** Books [questId] as the explorer and has the venue answer with [status]; returns its id. */
  private suspend fun book(
      questId: String,
      status: ReservationStatus = ReservationStatus.APPROVED,
  ): String {
    val id =
        reservations
            .createReservation(
                newPendingReservation(questId, VENUE_ID, TEST_EXPLORER_NAME, NOW),
                EXPLORER,
            )
            .getOrThrow()
    if (status != ReservationStatus.PENDING) reservations.updateStatus(id, status).getOrThrow()
    return id
  }

  /** Opens the completion of an approved reservation of [questId]. */
  private suspend fun TestScope.open(questId: String) {
    reservationId = book(questId)
    viewModel
    runCurrent()
  }

  private suspend fun stored() = fakeCompletions.observeForReservation(reservationId).first()

  private fun TestScope.waitForOfflineState() {
    runCurrent()
    advanceTimeBy(OFFLINE_HINT_DELAY_MS)
    runCurrent()
  }

  /** Where the fake stores the [upload]th photo of the reservation. */
  private fun location(upload: Int) = "gs://fake-bucket/proofs/$reservationId/photo-$upload"

  @Test
  fun theFormLoadsUntilItsQuestIsRead() = test {
    val gate = CompletableDeferred<Unit>().also { questRepository.gate = it }
    reservationId = book("fox")
    viewModel
    runCurrent()
    assertEquals(CompletionFormStatus.LOADING, state.status)

    gate.complete(Unit)
    runCurrent()

    assertEquals(CompletionFormStatus.READY, state.status)
  }

  @Test
  fun anApprovedReservationShowsItsQuestAndTheProofItAsksFor() = test {
    open("fox")

    assertEquals(CompletionFormStatus.READY, state.status)
    assertEquals("Find the fox", state.questTitle)
    assertEquals(quests.getQuest("fox")!!.requirements, state.requirements)
    assertEquals(ProofType.TEXT, state.proofType)
    assertEquals("", state.answer)
    assertEquals(SaveState.Idle, state.saveState)
  }

  @Test
  fun retakingAPhotoClearsItAndRequiresAnotherProof() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    assertTrue(state.canSubmit)
    viewModel.pickPhoto(null)
    assertEquals(null, state.photo)
    assertFalse(state.canSubmit)
  }

  // #910: the shrink runs in the ViewModel, so a rotation meanwhile, which only recreates the
  // picker, can't lose the photo
  @Test
  fun aChosenPhotoIsPreparedThenPickedAndItsSourceDeleted() = test {
    open("photo")
    val shrunk = CompletableDeferred<Uri>()
    shrink = { shrunk.await() }

    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()
    assertTrue(state.preparingPhoto)
    assertFalse(state.canSubmit)
    shrunk.complete(PHOTO)
    runCurrent()

    assertFalse(state.preparingPhoto)
    assertEquals(PHOTO, state.photo)
    assertTrue(state.canSubmit)
    // discardPhoto only deletes the camera's original; a gallery photo like this one is left alone
    assertEquals(listOf(OTHER_PHOTO), discarded)
  }

  @Test
  fun aPhotoTooBigOnceShrunkSaysSoPicksNothingAndDeletesItsSource() = test {
    open("photo")
    shrink = { throw PhotoTooBigException() }

    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()

    assertEquals(ProofPhotoError.TOO_BIG, state.photoError)
    assertEquals(null, state.photo)
    assertFalse(state.preparingPhoto)
    assertEquals(listOf(OTHER_PHOTO), discarded)
  }

  @Test
  fun anUnreadablePhotoSaysSoUntilTheErrorIsCleared() = test {
    open("photo")
    shrink = { throw IOException("Not a photo") }
    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()
    assertEquals(ProofPhotoError.UNREADABLE, state.photoError)
    assertEquals(null, state.photo)

    viewModel.clearPhotoError()

    assertEquals(null, state.photoError)
  }

  @Test
  fun anotherPhotoClearsTheLastPhotosError() = test {
    open("photo")
    shrink = { throw IOException("Not a photo") }
    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()
    shrink = { PHOTO }

    viewModel.usePhoto(OTHER_PHOTO)

    assertEquals(null, state.photoError)
    runCurrent()
    assertEquals(PHOTO, state.photo)
  }

  // Otherwise the copy stays on the phone until discardStale, a week later
  @Test
  fun aCopyTheFormLockedMeanwhileCantTakeIsDeleted() = test {
    open("photo")
    val shrunk = CompletableDeferred<Uri>()
    shrink = { shrunk.await() }
    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()

    fakeCompletions.submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door")).getOrThrow()
    fakeCompletions.approve(completionId(reservationId)).getOrThrow()
    runCurrent()
    shrunk.complete(PHOTO)
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertEquals(null, state.photo)
    assertEquals(listOf(PHOTO, OTHER_PHOTO), discarded)
  }

  // Leaving the screen cancels the shrink, but the camera's original is still deleted
  @Test
  fun leavingWhileAPhotoIsPreparedStillDeletesItsSource() = test {
    open("photo")
    shrink = { CompletableDeferred<Uri>().await() }
    viewModel.usePhoto(OTHER_PHOTO)
    runCurrent()

    ViewModelStore().apply { put("completion", viewModel) }.clear()
    runCurrent()

    assertEquals(listOf(OTHER_PHOTO), discarded)
  }

  @Test
  fun aPhotoQuestAsksForAPhoto() = test {
    open("photo")

    assertEquals(ProofType.PHOTO, state.proofType)
    assertEquals(null, state.photo)
  }

  @Test
  fun aReservationTheVenueHasNotApprovedIsUnavailable() = test {
    reservationId = book("fox", ReservationStatus.PENDING)
    viewModel
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
  }

  @Test
  fun aRejectedReservationIsUnavailable() = test {
    reservationId = book("fox", ReservationStatus.REJECTED)
    viewModel
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
  }

  @Test
  fun anUnknownReservationIsUnavailable() = test {
    reservationId = "nobody-booked-this"
    viewModel
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
  }

  @Test
  fun aQuestThatNoLongerExistsIsUnavailable() = test {
    reservationId = book("deleted")
    viewModel
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
  }

  @Test
  fun aReservationCancelledWhileTheFormIsOpenBecomesUnavailable() = test {
    open("fox")

    reservations.updateStatus(reservationId, ReservationStatus.CANCELLED).getOrThrow()
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
  }

  @Test
  fun aFailingReservationListenerFailsAndRetryingLoadsAgain() = test {
    reservationId = book("fox")
    listener.broken = true
    viewModel
    runCurrent()
    assertEquals(CompletionFormStatus.FAILED, state.status)

    listener.broken = false
    viewModel.onRetry()
    assertEquals(CompletionFormStatus.LOADING, state.status)
    runCurrent()

    assertEquals(CompletionFormStatus.READY, state.status)
  }

  @Test
  fun retryingWithoutAFailureDoesNothing() = test {
    open("fox")
    val listened = listener.collections

    viewModel.onRetry()
    runCurrent()

    assertEquals(listened, listener.collections)
  }

  @Test
  fun aBlankAnswerCannotBeSubmitted() = test {
    open("fox")
    viewModel.updateAnswer("   ")

    assertFalse(state.canSubmit)
    viewModel.submit()
    runCurrent()

    assertEquals(0, completions.calls)
    assertEquals(SaveState.Idle, state.saveState)
  }

  @Test
  fun aTextAnswerIsSubmittedTrimmedAndShowsSubmitted() = test {
    open("fox")
    viewModel.updateAnswer("  The fox is by the till  ")
    assertTrue(state.canSubmit)

    viewModel.submit()
    runCurrent()

    val completion = stored().single()
    assertEquals(Proof.Text("The fox is by the till"), completion.proof)
    assertEquals(reservationId, completion.reservationId)
    assertEquals(VENUE_ID, completion.venueId)
    assertEquals(EXPLORER, completion.explorerUid)
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertEquals(0, photos.uploads.size)
  }

  @Test
  fun aQuestCanBeSubmittedFromInsideItsRadius() = test {
    open("short-radius")
    locations.preciseLocation = Location(46.52205, 6.6330)
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(1, locations.preciseCalls)
    assertEquals(1, completions.calls)
    assertEquals(null, state.locationError)
  }

  @Test
  fun outsideTheQuestRadiusBlocksSubmissionEvenInsideTheVenueArea() = test {
    open("short-radius")
    // About 30 m from the venue: inside its 50 m area, outside this quest's 20 m radius.
    locations.preciseLocation = Location(46.52227, 6.6330)
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.TOO_FAR, state.locationError)
    assertEquals(SaveState.Idle, state.saveState)
    assertEquals(0, completions.calls)
    assertEquals("The fox", state.answer)
  }

  @Test
  fun missingPreciseLocationBlocksSubmissionWithoutLosingTheProof() = test {
    open("fox")
    locations.preciseLocation = null
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.UNAVAILABLE, state.locationError)
    assertEquals(SaveState.Idle, state.saveState)
    assertEquals(0, completions.calls)
    assertEquals("The fox", state.answer)
  }

  @Test
  fun aLocationProviderFailureLeavesTheProofReadyForRetry() = test {
    open("fox")
    locations.preciseFailure = IOException("location service unavailable")
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.UNAVAILABLE, state.locationError)
    assertEquals(SaveState.Idle, state.saveState)
    assertEquals("The fox", state.answer)
    assertEquals(0, completions.calls)

    locations.preciseFailure = null
    viewModel.submit()
    runCurrent()
    assertEquals(1, completions.calls)
  }

  @Test
  fun aQuestAwayFromItsVenueIsSubmittedFromItsOwnLocation() = test {
    // Its venue has no marker: the quest's own location is all the check needs
    venues = FakeVenueRepository(listOf(testVenue(id = VENUE_ID, location = null)))
    open("away")
    locations.preciseLocation = AWAY
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(null, state.locationError)
    assertEquals(1, completions.calls)
  }

  @Test
  fun aQuestAwayFromItsVenueCannotBeSubmittedFromTheVenue() = test {
    open("away")
    locations.preciseLocation = VENUE_LOCATION
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.TOO_FAR, state.locationError)
    assertEquals(0, completions.calls)
  }

  @Test
  fun aMissingVenueMarkerCannotAuthorizeSubmission() = test {
    venues = FakeVenueRepository(listOf(testVenue(id = VENUE_ID, location = null)))
    open("fox")
    viewModel.updateAnswer("The fox")

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.UNAVAILABLE, state.locationError)
    assertEquals(0, locations.preciseCalls)
    assertEquals(0, completions.calls)
  }

  @Test
  fun retryChecksTheCurrentLocationAgainAndClearsTheOldError() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    locations.preciseLocation = Location(46.5230, 6.6330)
    viewModel.submit()
    runCurrent()
    assertEquals(CompletionLocationError.TOO_FAR, state.locationError)

    locations.preciseLocation = VENUE_LOCATION
    viewModel.submit()
    runCurrent()

    assertEquals(2, locations.preciseCalls)
    assertEquals(null, state.locationError)
    assertEquals(1, completions.calls)
  }

  @Test
  fun aSecondTapWhileLocatingDoesNotStartAnotherRequest() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }

    viewModel.submit()
    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)
    assertEquals(1, locations.preciseCalls)
    assertEquals(0, completions.calls)

    gate.complete(Unit)
    runCurrent()
    assertEquals(1, completions.calls)
  }

  @Test
  fun approvalWithdrawnWhileLocatingPreventsTheWrite() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }
    viewModel.submit()
    runCurrent()

    reservations.updateStatus(reservationId, ReservationStatus.CANCELLED).getOrThrow()
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(CompletionFormStatus.UNAVAILABLE, state.status)
    assertEquals(0, completions.calls)
  }

  @Test
  fun reservationListenerFailureWhileLocatingUnlocksTheFormAfterRetry() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }
    viewModel.submit()
    runCurrent()

    listener.broken = true
    book("photo") // A new reservation emission makes the active listener fail.
    runCurrent()
    assertEquals(CompletionFormStatus.FAILED, state.status)

    gate.complete(Unit)
    runCurrent()
    assertEquals(SaveState.Idle, state.saveState)
    assertEquals(0, completions.calls)

    listener.broken = false
    viewModel.onRetry()
    runCurrent()
    assertEquals(CompletionFormStatus.READY, state.status)
    viewModel.submit()
    runCurrent()
    assertEquals(1, completions.calls)
  }

  @Test
  fun completionSavedDuringAnUnavailableFixRemainsSaved() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    locations.preciseLocation = null
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }
    viewModel.submit()
    runCurrent()

    val id =
        fakeCompletions
            .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("Earlier"))
            .getOrThrow()
            .let { completionId(reservationId) }
            .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(SaveState.Saved(id), state.saveState)
    assertEquals(0, completions.calls)
  }

  @Test
  fun completionSavedDuringASuccessfulFixIsNotSubmittedAgain() = test {
    open("fox")
    viewModel.updateAnswer("The fox")
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }
    viewModel.submit()
    runCurrent()

    val id =
        fakeCompletions
            .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("Earlier"))
            .getOrThrow()
            .let { completionId(reservationId) }
            .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(SaveState.Saved(id), state.saveState)
    assertEquals(0, completions.calls)
  }

  @Test
  fun anOutOfRangePhotoIsNeverUploaded() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    locations.preciseLocation = Location(46.5230, 6.6330)

    viewModel.submit()
    runCurrent()

    assertEquals(CompletionLocationError.TOO_FAR, state.locationError)
    assertTrue(photos.uploads.isEmpty())
    assertEquals(0, completions.calls)
  }

  @Test
  fun aTextQuestIgnoresAPickedPhoto() = test {
    open("fox")
    viewModel.pickPhoto(PHOTO)

    assertFalse(state.canSubmit)
  }

  @Test
  fun aPhotoQuestCannotBeSubmittedWithoutAPhoto() = test {
    open("photo")
    viewModel.updateAnswer("a written answer")

    assertFalse(state.canSubmit)
    viewModel.submit()
    runCurrent()

    assertEquals(0, completions.calls)
  }

  @Test
  fun openingDeletesTheStalePhotosButNotTheQueuedCopies() = test {
    val queued = File(QUEUED_PHOTO_PATH)
    queue.enqueue(QUEUED_RESERVATION_ID, VENUE_ID, EXPLORER, queued)

    open("photo")

    assertEquals(listOf(setOf(queued)), keptOnCleanup)
  }

  // A queued copy that is deleted can never be sent, so not knowing which are queued keeps all
  @Test
  fun openingDeletesNothingWhenTheQueuedCopiesCantBeRead() = test {
    queue.keptPhotosFailure = IllegalStateException()

    open("photo")

    assertTrue(keptOnCleanup.isEmpty())
  }

  @Test
  fun anOfflinePhotoIsQueuedInsteadOfUploaded() = test {
    connectivity.online.value = false
    open("photo")
    viewModel.pickPhoto(PHOTO)
    waitForOfflineState()

    viewModel.submit()
    runCurrent()

    assertEquals(listOf(PHOTO_FILE), queue.queued.map { it.photo })
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertTrue(photos.uploads.isEmpty())
    assertEquals(0, completions.calls)
    assertTrue(discarded.isEmpty())
  }

  @Test
  fun aFailedEnqueueShowsAnErrorAndKeepsThePhoto() = test {
    queue.forcedFailure = IOException("no space left")
    connectivity.online.value = false
    open("photo")
    viewModel.pickPhoto(PHOTO)
    waitForOfflineState()

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertEquals(PHOTO, state.photo)
  }

  // A photo still waiting to upload is replaced through the queue, so it can't overwrite this one
  @Test
  fun aWaitingPhotoIsReplacedThroughTheQueueEvenOnline() = test {
    open("photo")
    queue.enqueue(reservationId, VENUE_ID, EXPLORER, PHOTO_FILE)
    runCurrent()
    assertTrue(state.photoWaiting)
    viewModel.pickPhoto(PHOTO)

    viewModel.submit()
    runCurrent()

    assertEquals(2, queue.queued.size)
    assertTrue(photos.uploads.isEmpty())
  }

  // Only a file can be queued: another Uri shows the save error instead of crashing
  @Test
  fun queuingAPhotoThatIsNotAFileShowsAnError() = test {
    connectivity.online.value = false
    open("photo")
    viewModel.pickPhoto(Uri.parse("content://proof/photo"))
    waitForOfflineState()

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertTrue(queue.queued.isEmpty())
  }

  @Test
  fun writtenProofCanBeSubmittedOfflineAndRemainsEnabledAfterReconnect() = test {
    connectivity.online.value = false
    open("fox")
    viewModel.updateAnswer("Mochi")
    waitForOfflineState()
    assertTrue(state.offline)
    assertTrue(state.canSubmit)

    connectivity.online.value = true
    runCurrent()
    assertTrue(state.canSubmit)

    connectivity.online.value = false
    waitForOfflineState()
    viewModel.submit()
    runCurrent()
    assertEquals(Proof.Text("Mochi"), stored().single().proof)
  }

  @Test
  fun losingConnectivityWhileCheckingLocationQueuesThePhoto() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }

    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)
    connectivity.online.value = false
    waitForOfflineState()
    gate.complete(Unit)
    runCurrent()

    assertEquals(listOf(PHOTO_FILE), queue.queued.map { it.photo })
    assertTrue(photos.uploads.isEmpty())
    assertEquals(0, completions.calls)
  }

  @Test
  fun briefNetworkHandoverDuringLocationCheckDoesNotAbortThePhoto() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    val gate = CompletableDeferred<Unit>().also { locations.preciseGate = it }
    viewModel.submit()
    runCurrent()

    connectivity.online.value = false
    runCurrent()
    advanceTimeBy(OFFLINE_HINT_DELAY_MS - 1)
    assertFalse(state.offline)
    connectivity.online.value = true
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(Proof.Photo(location(1)), stored().single().proof)
  }

  @Test
  fun aFailedConnectivityObserverSendsThePhotoAtOnce() = test {
    val fail = CompletableDeferred<Unit>()
    connectivityRepository =
        object : ConnectivityRepository {
          override val isOnline = flow {
            emit(false)
            fail.await()
            throw IOException("Connectivity observer failed")
          }
        }
    open("photo")
    viewModel.pickPhoto(PHOTO)
    waitForOfflineState()

    fail.complete(Unit)
    runCurrent()

    assertTrue(state.canSubmit)
    viewModel.submit()
    runCurrent()
    assertEquals(Proof.Photo(location(1)), stored().single().proof)
  }

  @Test
  fun aPhotoIsUploadedThenSubmittedWithItsLocation() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    assertTrue(state.canSubmit)

    viewModel.submit()
    runCurrent()

    assertEquals(listOf(PHOTO), photos.uploads.values.toList())
    assertEquals(Proof.Photo(location(1)), stored().single().proof)
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun savingShowsWhileTheWriteIsPendingThenSubmitted() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    val gate = CompletableDeferred<Unit>().also { completions.gate = it }

    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)
    assertFalse(state.canSubmit)

    gate.complete(Unit)
    runCurrent()
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun aDoubleTapSubmitsOnce() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    val gate = CompletableDeferred<Unit>().also { completions.gate = it }

    viewModel.submit()
    viewModel.submit()
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(1, completions.calls)
    assertEquals(1, stored().size)
  }

  @Test
  fun aDoubleTapUploadsAPhotoOnce() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    val gate = CompletableDeferred<Unit>().also { completions.gate = it }

    viewModel.submit()
    viewModel.submit()
    runCurrent()
    gate.complete(Unit)
    runCurrent()

    assertEquals(1, photos.uploads.size)
    assertEquals(1, completions.calls)
  }

  @Test
  fun theFormCannotBeEditedWhileItIsSaving() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.gate = CompletableDeferred()

    viewModel.submit()
    runCurrent()
    viewModel.updateAnswer("something else")

    assertEquals("By the till", state.answer)
  }

  @Test
  fun aFailedSubmitKeepsTheAnswerAndCanBeRetried() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    fakeCompletions.forcedFailure = IOException("offline")

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertEquals("By the till", state.answer)
    assertTrue(state.canSubmit)
    assertTrue(stored().isEmpty())

    fakeCompletions.forcedFailure = null
    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertEquals(1, stored().size)
  }

  @Test
  fun aFailedUploadSubmitsNothingAndTheRetryUploadsAgain() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    photos.forcedFailure = IOException("offline")

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertEquals(PHOTO, state.photo)
    assertEquals(0, completions.calls)

    photos.forcedFailure = null
    viewModel.submit()
    runCurrent()

    assertEquals(1, photos.uploads.size)
    assertEquals(Proof.Photo(location(1)), stored().single().proof)
  }

  @Test
  fun aSubmitThatFailsAfterTheUploadReusesTheUploadOnRetry() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    fakeCompletions.forcedFailure = IOException("offline")
    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Failed, state.saveState)

    fakeCompletions.forcedFailure = null
    viewModel.submit()
    runCurrent()

    assertEquals(1, photos.uploads.size)
    assertEquals(Proof.Photo(location(1)), stored().single().proof)
  }

  // App storage keeps the copy until its proof is saved, then it isn't needed anymore
  @Test
  fun theAppsCopyOfAPhotoIsDeletedOnceItsProofIsSaved() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    fakeCompletions.forcedFailure = IOException("offline")
    viewModel.submit()
    runCurrent()
    // A failed submit keeps the copy, so trying again sends the same photo
    assertEquals(emptyList<Uri>(), discarded)

    fakeCompletions.forcedFailure = null
    viewModel.submit()
    runCurrent()

    assertEquals(listOf(PHOTO), discarded)
  }

  // The write may still be refused, so the form waits to send and the photo copy stays
  @Test
  fun aSubmitTheServerHasNotConfirmedWaitsToSendAndKeepsThePhotoCopy() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    completions.queued = true
    unsent.value = setOf(reservationId)

    viewModel.submit()
    runCurrent()

    assertTrue(state.sendingLater)
    assertEquals(SaveState.Idle, state.saveState)
    assertFalse(state.isEditable)
    assertFalse(state.canSubmit)
    assertEquals(emptyList<Uri>(), discarded)
    assertEquals(Proof.Photo(location(1)), stored().single().proof)
  }

  @Test
  fun aConfirmedSubmitIsSavedAndDoesNotWaitToSend() = test {
    open("fox")
    viewModel.updateAnswer("By the till")

    viewModel.submit()
    runCurrent()

    assertFalse(state.sendingLater)
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun aSubmitTheServerHasNotConfirmedIsSavedOnceItDoes() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.submit()
    runCurrent()
    assertTrue(state.sendingLater)

    unsent.value = emptySet()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertFalse(state.sendingLater)
  }

  // Their proof is on the server, but this explorer's write is still queued and will replace it
  @Test
  fun aProofAnotherMemberSentDoesNotEndMyWaitingToSend() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.submit()
    runCurrent()
    assertTrue(state.sendingLater)

    fakeCompletions.submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door")).getOrThrow()
    unsent.value = emptySet()
    runCurrent()

    assertTrue(state.sendingLater)
    assertEquals(SaveState.Idle, state.saveState)
  }

  // Only the server can have rejected it, so it has the proof: the form unlocks for a new one
  @Test
  fun aProofRejectedWhileWaitingToSendUnlocksTheForm() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.submit()
    runCurrent()
    assertTrue(state.sendingLater)

    fakeCompletions.reject(completionId(reservationId), "Not the right fox").getOrThrow()
    unsent.value = emptySet()
    runCurrent()

    assertFalse(state.sendingLater)
    assertEquals(SaveState.Idle, state.saveState)
    assertTrue(state.isEditable)
    assertEquals("By the till", state.answer)
  }

  @Test
  fun aProofApprovedWhileWaitingToSendShowsSubmitted() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.submit()
    runCurrent()
    assertTrue(state.sendingLater)

    fakeCompletions.approve(completionId(reservationId)).getOrThrow()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun aTeammatesProofApprovedWhileWaitingToSendLocksTheForm() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.submit()
    runCurrent()

    fakeCompletions.submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door")).getOrThrow()
    fakeCompletions.approve(completionId(reservationId)).getOrThrow()
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertFalse(state.canSubmit)
  }

  // The server has the proof before the submit's answer comes: nothing else would settle the form
  @Test
  fun aSubmitTheServerConfirmedBeforeItEndedIsSaved() = test {
    open("fox")
    val submitGate = CompletableDeferred<Unit>().also { completions.gate = it }
    completions.queued = true
    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()

    fakeCompletions
        .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("By the till"))
        .getOrThrow()
    runCurrent()
    submitGate.complete(Unit)
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertFalse(state.sendingLater)
  }

  // The listener showed the approved proof first: the late answer to the submit doesn't undo it
  @Test
  fun anUnconfirmedSubmitEndingAfterTheApprovedProofShowsSubmitted() = test {
    open("fox")
    val submitGate = CompletableDeferred<Unit>().also { completions.gate = it }
    completions.queued = true
    unsent.value = setOf(reservationId)
    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()

    fakeCompletions.submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("Earlier")).getOrThrow()
    fakeCompletions.approve(completionId(reservationId)).getOrThrow()
    runCurrent()
    submitGate.complete(Unit)
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertFalse(state.sendingLater)
  }

  @Test
  fun aNewPhotoAfterAFailureIsUploadedInsteadOfTheOldOne() = test {
    open("photo")
    viewModel.pickPhoto(PHOTO)
    fakeCompletions.forcedFailure = IOException("offline")
    viewModel.submit()
    runCurrent()

    fakeCompletions.forcedFailure = null
    viewModel.pickPhoto(OTHER_PHOTO)
    viewModel.submit()
    runCurrent()

    assertEquals(listOf(PHOTO, OTHER_PHOTO), photos.uploads.values.toList())
    assertEquals(Proof.Photo(location(2)), stored().single().proof)
  }

  /** Opens the photo quest with a proof that failed to upload for good, and picks a new photo. */
  private suspend fun TestScope.openWithAFailedUpload() {
    open("photo")
    queue.enqueue(reservationId, VENUE_ID, EXPLORER, PHOTO_FILE).getOrThrow()
    queue.fail(reservationId)
    runCurrent()
    viewModel.pickPhoto(OTHER_PHOTO)
  }

  // Retrying the failed photo would replace the new proof on the server (#911)
  @Test
  fun aNewProofSentOnlineCancelsTheFailedUpload() = test {
    openWithAFailedUpload()

    viewModel.submit()
    runCurrent()

    assertEquals(listOf(reservationId), queue.cancelled)
    assertEquals(emptyMap<String, UploadFailure>(), queue.failed.first())
  }

  // A text proof cancels only its own reservation's, where nothing is queued
  @Test
  fun aTextProofLeavesTheOtherQueuedProofsAlone() = test {
    queue.enqueue(QUEUED_RESERVATION_ID, VENUE_ID, EXPLORER, File(QUEUED_PHOTO_PATH)).getOrThrow()
    open("fox")
    viewModel.updateAnswer("By the till")

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertEquals(listOf(reservationId), queue.cancelled)
    assertEquals(setOf(QUEUED_RESERVATION_ID), queue.waiting.first())
  }

  // Firestore sends the written proof itself, so the failed one is replaced already
  @Test
  fun aNewProofTheServerHasNotConfirmedAlsoCancelsTheFailedUpload() = test {
    openWithAFailedUpload()
    completions.queued = true
    unsent.value = setOf(reservationId)

    viewModel.submit()
    runCurrent()

    assertTrue(state.sendingLater)
    assertEquals(listOf(reservationId), queue.cancelled)
    assertEquals(emptyMap<String, UploadFailure>(), queue.failed.first())
  }

  // Nothing replaced the failed proof, so it can still be tried again
  @Test
  fun aFailedSubmitKeepsTheFailedUpload() = test {
    openWithAFailedUpload()
    fakeCompletions.forcedFailure = IOException("offline")

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertTrue(queue.cancelled.isEmpty())
    assertEquals(setOf(reservationId), queue.failed.first().keys)
  }

  @Test
  fun aNewProofIsSavedEvenIfTheFailedUploadCantBeCancelled() = test {
    openWithAFailedUpload()
    queue.cancelFailure = IOException("disk full")

    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertEquals(setOf(reservationId), queue.failed.first().keys)
  }

  @Test
  fun anApprovedCompletionShowsSubmittedWhenTheFormOpens() = test {
    reservationId = book("fox")
    fakeCompletions
        .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("By the till"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    viewModel
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertFalse(state.canSubmit)
    viewModel.submit()
    runCurrent()
    assertEquals(0, completions.calls)
  }

  @Test
  fun aRejectedCompletionCanBeAnsweredWithANewProof() = test {
    reservationId = book("fox")
    val id =
        fakeCompletions
            .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("By the till"))
            .getOrThrow()
            .let { completionId(reservationId) }
    fakeCompletions.reject(id, "Not the right fox").getOrThrow()
    viewModel
    runCurrent()
    assertEquals(SaveState.Idle, state.saveState)
    assertTrue(state.isEditable)
    assertEquals("Not the right fox", state.rejectReason)

    viewModel.updateAnswer("The right fox")
    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(id), state.saveState)
    assertNull(state.rejectReason)
    assertEquals(Proof.Text("The right fox"), stored().single().proof)
    assertEquals(CompletionStatus.PENDING, stored().single().status)
  }

  // Anyone in the party can send the new proof, so each member needs the reason (#1071)
  @Test
  fun aTeammatesRejectedProofGivesTheVenuesReason() = test {
    reservationId = book("fox")
    fakeCompletions.submit(reservationId, VENUE_ID, FRIEND, Proof.Text("Blurry")).getOrThrow()
    fakeCompletions.reject(completionId(reservationId), "Too blurry").getOrThrow()
    viewModel
    runCurrent()

    assertEquals("Too blurry", state.rejectReason)
    assertTrue(state.isEditable)
  }

  @Test
  fun aFirstProofHasNoRejectReason() = test {
    open("fox")

    assertEquals(CompletionFormStatus.READY, state.status)
    assertNull(state.rejectReason)
  }

  // The party has one proof: a member can send a new one over a teammate's that is still waiting
  @Test
  fun aTeammatesPendingProofCanBeReplacedByANewProof() = test {
    reservationId = book("fox")
    fakeCompletions.submit(reservationId, VENUE_ID, FRIEND, Proof.Text("Blurry")).getOrThrow()
    viewModel
    runCurrent()
    assertFalse(state.sentByTeammate)
    assertTrue(state.isEditable)
    assertNull(state.rejectReason)

    viewModel.updateAnswer("Sharp")
    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
    assertEquals(EXPLORER, stored().single().explorerUid)
    assertEquals(Proof.Text("Sharp"), stored().single().proof)
  }

  @Test
  fun aCompletionOfAnotherReservationDoesNotCount() = test {
    val other = book("fox")
    fakeCompletions.submit(other, VENUE_ID, EXPLORER, Proof.Text("By the till")).getOrThrow()
    open("photo")

    assertEquals(SaveState.Idle, state.saveState)
  }

  @Test
  fun anApprovedCompletionThatAppearsWhileTheFormIsOpenShowsSubmitted() = test {
    open("fox")
    assertEquals(SaveState.Idle, state.saveState)

    fakeCompletions
        .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("By the till"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  // Not saved, so the screen doesn't close as if this member's proof was sent
  @Test
  fun aTeammatesCompletionOfTheSameReservationShowsSentByTeammate() = test {
    reservationId = book("fox")
    fakeCompletions
        .submit(reservationId, VENUE_ID, FRIEND, Proof.Text("By the till"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    viewModel
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertEquals(SaveState.Idle, state.saveState)
    assertFalse(state.isEditable)
  }

  @Test
  fun aTeammateSendingWhileTheFormIsOpenLocksItWithoutSaving() = test {
    open("fox")
    viewModel.updateAnswer("By the till")
    assertTrue(state.canSubmit)

    fakeCompletions
        .submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertEquals(SaveState.Idle, state.saveState)
    assertFalse(state.canSubmit)
    viewModel.updateAnswer("Changed")
    assertEquals("By the till", state.answer)
    viewModel.submit()
    runCurrent()
    assertEquals(0, completions.calls)
  }

  // The teammate's proof clears an earlier send's error, which no longer applies
  @Test
  fun aTeammatesProofAfterAFailedSendClearsTheError() = test {
    fakeCompletions.forcedFailure = IOException("offline")
    open("fox")
    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Failed, state.saveState)

    fakeCompletions.forcedFailure = null
    fakeCompletions
        .submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertEquals(SaveState.Idle, state.saveState)
  }

  // Both members send at once and the teammate's arrives first: this member's send then fails as
  // already stored, and the form shows the teammate's proof rather than an error to retry
  @Test
  fun aSendBeatenByATeammateEndsAsSentByTeammate() = test {
    open("fox")
    val submitGate = CompletableDeferred<Unit>().also { completions.gate = it }
    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)

    fakeCompletions
        .submit(reservationId, VENUE_ID, FRIEND, Proof.Text("At the door"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)
    submitGate.complete(Unit)
    runCurrent()

    assertTrue(state.sentByTeammate)
    assertEquals(SaveState.Idle, state.saveState)
    assertEquals(FRIEND, stored().single().explorerUid)
  }

  @Test
  fun aSubmitRefusedAsAlreadyStoredDoesNotUndoSubmitted() = test {
    reservationId = book("fox")
    // Completed earlier, but the listener's first answer is still on its way
    fakeCompletions
        .submit(reservationId, VENUE_ID, EXPLORER, Proof.Text("By the till"))
        .getOrThrow()
        .let { completionId(reservationId) }
        .also { fakeCompletions.approve(it).getOrThrow() }
    val listenerGate = CompletableDeferred<Unit>().also { completions.listenerGate = it }
    val submitGate = CompletableDeferred<Unit>().also { completions.gate = it }
    viewModel
    runCurrent()
    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()
    assertEquals(SaveState.Saving, state.saveState)

    listenerGate.complete(Unit)
    runCurrent()
    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)

    submitGate.complete(Unit) // the submit now fails: it is already stored
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun aFailingCompletionListenerLeavesTheFormUsable() = test {
    completions.listenerFails = true
    open("fox")
    assertEquals(CompletionFormStatus.READY, state.status)

    viewModel.updateAnswer("By the till")
    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Saved(completionId(reservationId)), state.saveState)
  }

  @Test
  fun aTrimmedAnswerAtTheLimitIsAllowedAndStoredWhole() = test {
    open("fox")
    val answer = "x".repeat(MAX_TEXT_ANSWER_LENGTH)
    viewModel.updateAnswer("  $answer  ")
    viewModel.submit()
    runCurrent()

    assertEquals(Proof.Text(answer), stored().single().proof)
    assertTrue(state.saveState is SaveState.Saved)
  }

  @Test
  fun oversizedUploadedLocationFailsWithoutCrashingOrSubmitting() = test {
    photoRepository =
        object : ProofPhotoRepository by photos {
          override suspend fun upload(reservationId: String, photo: Uri) =
              Result.success("x".repeat(2001))
        }
    open("photo")
    viewModel.pickPhoto(PHOTO)
    viewModel.submit()
    runCurrent()

    assertEquals(SaveState.Failed, state.saveState)
    assertEquals(PHOTO, state.photo)
    assertTrue(state.isEditable)
    assertEquals(0, completions.calls)
    assertTrue(stored().isEmpty())
  }

  private companion object {
    const val EXPLORER = "explorer"
    const val FRIEND = "friend"
    const val NOW = 1_800_000_000_000L
    const val QUEUED_PHOTO_PATH = "/proofs/proof-queued.jpg"
    const val QUEUED_RESERVATION_ID = "queued-reservation"
    val VENUE_LOCATION = Location(46.5220, 6.6330)
    /** Where the quest "away" takes place, kilometres from its venue. */
    val AWAY = Location(46.5191, 6.5668)
    /** A copy PhotoFiles keeps, as the picker gives. */
    val PHOTO: Uri = Uri.fromFile(File("/proofs/proof-1.jpg"))

    /**
     * [PHOTO] as the file the app queues. Compare files, not path strings: on Windows a Uri's path
     * (/C:\…) and a File's (C:\…) differ though they name the same file (#682). Built with
     * toFile(), as the app does: File("/proofs/proof-1.jpg") has no drive letter on Windows.
     */
    val PHOTO_FILE: File = PHOTO.toFile()
    val OTHER_PHOTO: Uri = Uri.parse("content://media/photos/2")
  }
}

/** Delegates to [inner], and can have the explorer's reservations fail when collected. */
private class BreakableReservations(private val inner: ReservationRepository) :
    ReservationRepository by inner {
  var broken = false

  /** How many times the explorer's reservations were collected. */
  var collections = 0
    private set

  override fun observeForExplorer(uid: String): Flow<List<Reservation>> = flow {
    collections++
    inner.observeForExplorer(uid).collect {
      if (broken) throw IOException("offline")
      emit(it)
    }
  }
}

/**
 * Delegates to [inner], counting [submit] calls and holding each one until [gate] completes. Its
 * listener of a reservation's completions can be held until [listenerGate] completes, or made to
 * fail, as a backend stopping it would.
 */
private class GatedCompletions(private val inner: CompletionRepository) :
    CompletionRepository by inner {
  var gate: CompletableDeferred<Unit>? = null
  var listenerGate: CompletableDeferred<Unit>? = null
  var listenerFails = false
  /**
   * Whether a submit is written but not confirmed by the server, as when the device went offline.
   */
  var queued = false
  var calls = 0
    private set

  override suspend fun submit(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      proof: Proof,
      proofId: String,
  ): Result<WriteConfirmation> {
    calls++
    gate?.await()
    return inner.submit(reservationId, venueId, explorerUid, proof, proofId).map {
      if (queued) WriteConfirmation.QUEUED else it
    }
  }

  override fun observeForReservation(reservationId: String): Flow<List<Completion>> = flow {
    listenerGate?.await()
    if (listenerFails) throw IOException("denied")
    emitAll(inner.observeForReservation(reservationId))
  }
}

/** Delegates to [inner], holding every quest read until [gate] completes. */
private class GatedQuests(private val inner: QuestRepository) : QuestRepository by inner {
  var gate: CompletableDeferred<Unit>? = null

  override suspend fun getQuest(questId: String): Quest? {
    gate?.await()
    return inner.getQuest(questId)
  }
}
