// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.location.LocationManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.photo.testImage
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.completionId
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.reservation.withUnsent
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real screen and ViewModel, with repository fakes: UI actions must reach stored results. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class CompletionScreenFlowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val reservations = FakeReservationRepository()
  private val completions = FakeCompletionRepository()
  private val photos = FakeProofPhotoRepository()
  private val connectivity = FakeConnectivityRepository()
  private val venue = testVenue()
  private val locations = FakeLocationRepository(venue.location)
  private val store = ViewModelStore()
  private lateinit var viewModel: CompletionViewModel
  private val submitted = mutableListOf<String>()
  private var loadFails = false
  /**
   * Whether a submit is written but not confirmed by the server, as when the device went offline.
   */
  private var queued = false
  /** The reservations whose proof the server hasn't confirmed yet. */
  private val unsent = MutableStateFlow(emptySet<String>())
  private var backCalls = 0
  private var venueName by mutableStateOf(venue.name)
  /** Completed when a taken or picked photo has been shrunk; already, unless a test holds it. */
  private var shrunk = CompletableDeferred(Unit)

  @After
  fun clear() {
    compose.runOnIdle { store.clear() }
  }

  /** Shows the form of a new approved reservation; returns that reservation's id. */
  private fun show(
      proofType: ProofType = ProofType.TEXT,
      expectedStatus: CompletionFormStatus = CompletionFormStatus.READY,
      results: FakeActivityResults = FakeActivityResults(),
      restoration: StateRestorationTester? = null,
  ): String {
    shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
    val reservationId = runBlocking {
      reservations
          .createReservation(newPendingReservation("quest", venue.id, "Ada", 1_000), "explorer")
          .getOrThrow()
          .also { reservations.updateStatus(it, ReservationStatus.APPROVED).getOrThrow() }
    }
    compose.runOnIdle {
      viewModel =
          CompletionViewModel(
              reservationId,
              "explorer",
              object : ReservationRepository by reservations {
                override fun observeForExplorer(uid: String) = flow {
                  if (loadFails) throw IOException("offline")
                  emitAll(reservations.observeForExplorer(uid))
                }
              },
              FakeQuestRepository(initialQuests = listOf(testQuest(proofType = proofType))),
              FakeVenueRepository(listOf(venue)),
              locations,
              object : CompletionRepository by completions {
                    override suspend fun submit(
                        reservationId: String,
                        venueId: String,
                        explorerUid: String,
                        proof: Proof,
                        proofId: String,
                    ) =
                        completions
                            .submit(reservationId, venueId, explorerUid, proof, proofId)
                            .map { if (queued) WriteConfirmation.QUEUED else it }
                  }
                  .withUnsent(unsent),
              photos,
              connectivity,
              FakeProofUploadQueue(),
              discardPhoto = { true },
              discardStalePhotos = { 0 },
              shrinkPhoto = {
                shrunk.await()
                testImage(app, 80, 60)
              },
          )
      store.put("completion", viewModel)
    }
    val content: @Composable () -> Unit = {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides results) {
        AroundAppTheme {
          CompletionScreen(viewModel, venueName, { backCalls++ }, { submitted += it })
        }
      }
    }
    if (restoration == null) compose.setContent(content) else restoration.setContent(content)
    compose.waitUntil { viewModel.uiState.value.status == expectedStatus }
    return reservationId
  }

  // The venue approves a teammate's proof while the form is open: the screen says so and stays open
  @Test
  fun aTeammatesApprovedProofKeepsTheScreenOpenAndSaysSo() {
    val reservationId = show()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("Mochi")

    runBlocking {
      val sent =
          completions
              .submit(reservationId, venue.id, "friend", Proof.Text("By the till"))
              .getOrThrow()
              .let { completionId(reservationId) }
      completions.approve(sent).getOrThrow()
    }

    compose
        .onNodeWithTag(C.Tag.COMPLETION_HINT)
        .assertTextContains(app.getString(R.string.completion_sent_by_teammate))
    compose
        .onNodeWithTag(C.Tag.COMPLETION_SUBMIT)
        .assertTextContains(app.getString(R.string.completion_sent))
        .assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.COMPLETION_SCREEN).assertIsDisplayed()
    assertEquals(emptyList<String>(), submitted)
  }

  // A submit the server hasn't confirmed keeps the form open, saying it waits to send
  @Test
  fun anUnconfirmedSubmitKeepsTheScreenOpenWaitingToSend() {
    queued = true
    val reservationId = show()
    unsent.value = setOf(reservationId)
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("Mochi")

    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).performClick()
    compose.waitUntil { viewModel.uiState.value.sendingLater }

    compose
        .onNodeWithTag(C.Tag.COMPLETION_SUBMIT)
        .assertTextContains(app.getString(R.string.waiting_to_send))
        .assertIsNotEnabled()
    compose
        .onNodeWithTag(C.Tag.COMPLETION_HINT)
        .assertTextContains(app.getString(R.string.waiting_to_send_note))
    compose.onNodeWithContentDescription(app.getString(R.string.completion_back)).assertIsEnabled()
    compose.onNodeWithTag(C.Tag.COMPLETION_SCREEN).assertIsDisplayed()
    assertEquals(emptyList<String>(), submitted)
  }

  // The screen waits to send until the server has the proof, then closes as for any sent proof
  @Test
  fun anUnconfirmedSubmitClosesTheScreenOnceTheServerHasTheProof() {
    queued = true
    val reservationId = show()
    unsent.value = setOf(reservationId)
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("Mochi")
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).performClick()
    compose.waitUntil { viewModel.uiState.value.sendingLater }
    compose.waitForIdle()
    assertEquals(emptyList<String>(), submitted)

    unsent.value = emptySet()
    compose.waitForIdle()
    compose.waitUntil { submitted.isNotEmpty() }

    assertEquals(listOf(completionId(reservationId)), submitted)
  }

  @Test
  fun failedTextSubmitRetriesTheSameProofAndReportsTheStoredCompletionOnce() {
    completions.forcedFailure = IOException("offline")
    show()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("  Mochi  ")
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).performClick()
    compose.onNodeWithTag(C.Tag.COMPLETION_SAVE_ERROR).assertIsDisplayed()
    assertEquals("  Mochi  ", viewModel.uiState.value.answer)
    assertEquals(
        emptyList<Any>(),
        runBlocking { completions.observeForVenue(venue.id).first() },
    )
    completions.forcedFailure = null
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertTextContains("Try again").performClick()
    compose.waitUntil { submitted.size == 1 }
    val stored = runBlocking { completions.observeForVenue(venue.id).first().single() }
    assertEquals(Proof.Text("Mochi"), stored.proof)
    assertEquals(listOf(stored.id), submitted)
    compose.runOnIdle { venueName = "Updated venue name" }
    compose
        .onNodeWithTag(C.Tag.COMPLETION_SUBMIT)
        .assertTextContains("Proof sent")
        .assertIsNotEnabled()
    assertEquals(listOf(stored.id), submitted)
  }

  @Test
  fun screenCanReloadAfterARepositoryFailure() {
    loadFails = true
    show(expectedStatus = CompletionFormStatus.FAILED)
    compose.onNodeWithText("Could not load this quest. Please try again.").assertIsDisplayed()
    loadFails = false
    compose.onNodeWithText("Try again").performClick()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsNotEnabled()
  }

  @Test
  fun textPreviewPresentsAnEmptyTextForm() {
    compose.setContent { CompletionTextPreview() }
    compose.onNodeWithText("Find the hidden fox").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsNotEnabled()
  }

  @Test
  fun photoPreviewPresentsCameraAndGalleryInsteadOfAnAnswer() {
    compose.setContent { CompletionPhotoPreview() }
    compose.onNodeWithText("Find the hidden fox").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsNotEnabled()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun photoFormSaysThePhotoIsSentOnceOnline() {
    show(proofType = ProofType.PHOTO)
    compose.runOnIdle { viewModel.pickPhoto(testImage(app, 80, 60)) }
    val submit = compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT)
    val hint = compose.onNodeWithTag(C.Tag.OFFLINE_HINT)
    submit.assertIsEnabled()
    hint.assertDoesNotExist()

    compose.runOnIdle { connectivity.online.value = false }
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(OFFLINE_HINT_DELAY_MS))
    hint.assertIsDisplayed()
    compose.onNodeWithText(app.getString(R.string.offline_photo_sent_later)).assertIsDisplayed()
    submit.assertIsEnabled()

    compose.runOnIdle { connectivity.online.value = true }
    hint.assertDoesNotExist()
    submit.assertIsEnabled()
  }

  // A readable photo, decoded with native graphics: the picker retakes a photo it can't preview,
  // in the background, which raced the tap on "Retake" (#393)
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun photoRetakeClearsTheViewModelAndRequiresAnotherPhoto() {
    show(ProofType.PHOTO)
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).assertIsDisplayed()
    compose.runOnIdle { viewModel.pickPhoto(testImage(app, 80, 60)) }
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_RETAKE).performClick()
    compose.runOnIdle { assertNull(viewModel.uiState.value.photo) }
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsNotEnabled()
  }

  // #910: rotating right after picking recreates the picker while its photo is shrunk; the photo
  // must still fill the form
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aPhotoPickedJustBeforeARotationStillFillsTheForm() {
    shrunk = CompletableDeferred()
    val restoration = StateRestorationTester(compose)
    show(
        ProofType.PHOTO,
        results = FakeActivityResults(gallery = testImage(app, 80, 60)),
        restoration = restoration,
    )
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).performClick()
    compose.waitUntil { viewModel.uiState.value.preparingPhoto }
    // Locked while the photo is prepared, so a second pick can't start a second shrink, and the
    // lock survives the rotation, since it lives in the ViewModel
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).assertIsNotEnabled()

    restoration.emulateSavedInstanceStateRestore()
    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_GALLERY).assertIsNotEnabled()
    shrunk.complete(Unit)

    compose.onNodeWithTag(C.Tag.PROOF_PHOTO_RETAKE).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsEnabled()
  }

  @Test
  fun systemBackCannotLeaveWhileTheLocationCheckIsSaving() {
    locations.preciseGate = CompletableDeferred()
    show()
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("Mochi")
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).performClick()
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).assertIsNotEnabled()
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      assertFalse(compose.activity.isFinishing)
      assertEquals(0, backCalls)
      locations.preciseLocation = null
      locations.preciseGate!!.complete(Unit)
    }
    compose.onNodeWithContentDescription("Back").performClick()
    assertEquals(1, backCalls)
    assertEquals(0, submitted.size)
  }
}
