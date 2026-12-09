// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.net.Uri
import android.util.Log
import androidx.core.net.toFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.distanceTo
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueueProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.completionId
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.SaveState
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the completion of the reservation [reservationId], sent for its party by the member
 * [explorerUid]: its quest, the proof it asks for, what the member filled in, and submitting it.
 *
 * The form is [CompletionFormStatus.READY] only while the reservation is approved, and
 * [SaveState.Saved] once [explorerUid]'s proof is sent, even if the answer to the submit was lost,
 * or once the venue approved their completion. A completion that is still waiting or was rejected,
 * whoever sent it, doesn't close the form: submitting replaces it with a new proof. Once the venue
 * approved another member's, the form is locked with [CompletionUiState.sentByTeammate] instead, so
 * the screen says so rather than closing as if this member's proof was sent; a photo this member
 * already uploaded stays in storage. If loading the reservation fails, it is
 * [CompletionFormStatus.FAILED] until [onRetry]; if listening to completions fails, it stays
 * usable, as the repository refuses to replace an approved one. A photo is uploaded through
 * [proofPhotoRepository] first, and not again when only the submit failed. Once its proof is saved,
 * the app's copy of the photo is deleted with [discardPhoto], `PhotoFiles.discard` in the app.
 * Offline, a photo proof is queued in [proofUploadQueue] instead, which sends it once online. A
 * proof written online cancels the queue's proof that failed to upload, so retrying that one can't
 * replace it (#911).
 *
 * On opening, the photos an earlier visit left behind are deleted with [discardStalePhotos],
 * `PhotoFiles.discardStale` in the app, except the copies [proofUploadQueue] still needs; if those
 * can't be read, nothing is deleted, since a queued copy that is gone can't be sent (#615).
 */
class CompletionViewModel(
    private val reservationId: String,
    private val explorerUid: String,
    private val reservationRepository: ReservationRepository,
    private val questRepository: QuestRepository,
    private val venueRepository: VenueRepository,
    private val locationRepository: LocationRepository,
    private val completionRepository: CompletionRepository,
    private val proofPhotoRepository: ProofPhotoRepository,
    connectivityRepository: ConnectivityRepository,
    private val proofUploadQueue: ProofUploadQueue,
    private val discardPhoto: suspend (Uri) -> Boolean,
    private val discardStalePhotos: suspend (keep: Set<File>) -> Int,
) : ViewModel() {
  private val mutableUiState = MutableStateFlow(CompletionUiState())
  /** What the completion screen shows now; the screen observes it. */
  val uiState: StateFlow<CompletionUiState> = mutableUiState.asStateFlow()

  private var listening: Job? = null

  /** The venue of the reservation, once it is known to be approved. */
  private var venueId: String? = null
  private var questRadiusMeters: Int? = null
  /** The quest's own location, or null when it takes place at its venue. */
  private var questLocation: Location? = null

  /** The party's completion as the listener last showed it. */
  private var seen: Completion? = null

  /** The photo that was uploaded last, with the Storage location it was stored at. */
  private var uploaded: Pair<Uri, String>? = null

  init {
    viewModelScope.launch {
      connectivityRepository.observeOffline(TAG).collect { offline ->
        mutableUiState.update { it.copy(offline = offline) }
      }
    }
    viewModelScope.launch {
      proofUploadQueue.waiting.collect { waiting ->
        mutableUiState.update { it.copy(photoWaiting = reservationId in waiting) }
      }
    }
    viewModelScope.launch {
      proofUploadQueue
          .keptPhotos()
          .fold(
              { discardStalePhotos(it) },
              { Log.w(TAG, "Reading the queued proof photos failed; none are deleted", it) },
          )
    }
    listen()
  }

  /** Called when the explorer types [answer] for a text proof; ignored once the form is locked. */
  fun updateAnswer(answer: String) {
    mutableUiState.update { if (it.isEditable) it.copy(answer = answer) else it }
  }

  /** Called when the explorer takes or picks [photo]; ignored once the form is locked. */
  fun pickPhoto(photo: Uri?) {
    mutableUiState.update { if (it.isEditable) it.copy(photo = photo) else it }
  }

  /**
   * Called when the explorer submits the proof. Does nothing unless the proof is filled in and the
   * form is not already saving or saved, so a double tap submits once. A failure, at the upload or
   * at the submit, keeps what the explorer filled in and shows [SaveState.Failed]; calling this
   * again retries. A precise location is checked before any photo upload or completion write.
   * Offline once it is checked, a photo proof is queued instead of uploaded. A submit the server
   * hasn't confirmed in time locks the form as [CompletionUiState.sendingLater] instead of saving.
   */
  fun submit() {
    val form = mutableUiState.value
    val venueId = venueId
    val questRadius = questRadiusMeters
    if (!form.canSubmit || venueId == null || questRadius == null) return
    mutableUiState.update { it.copy(saveState = SaveState.Saving, locationError = null) }
    viewModelScope.launch {
      val locationError = locationError(venueId, questRadius)
      val current = mutableUiState.value
      when {
        locationError != null -> finishSubmit(SaveState.Idle, locationError)
        current.saveState is SaveState.Saved -> Unit
        current.sentByTeammate -> finishSubmit(SaveState.Idle)
        // Approval may be withdrawn while the device is finding its position.
        current.status != CompletionFormStatus.READY -> finishSubmit(SaveState.Idle)
        current.photoSentLater || current.photoWaiting -> finishSubmit(enqueueProof(form, venueId))
        else ->
            submitProof(form, venueId).let {
              finishSubmit(it.saveState, sendingLater = it.sendingLater)
            }
      }
    }
  }

  /**
   * Queues the photo of [form] to be sent once online; its copy is deleted once it is. The form
   * then shows as saved, so the screen closes; sending a new photo later replaces the queued one.
   */
  private suspend fun enqueueProof(form: CompletionUiState, venueId: String): SaveState {
    // toFile() throws on a Uri that isn't a file: the form shows the save error instead of crashing
    val photo = runCatching { checkNotNull(form.photo).toFile() }
    val queued =
        photo.fold(
            { proofUploadQueue.enqueue(reservationId, venueId, explorerUid, it) },
            { Result.failure(it) },
        )
    return queued.fold(
        { SaveState.Saved(completionId(reservationId)) },
        {
          Log.w(TAG, "Queuing the proof photo of $reservationId failed", it)
          SaveState.Failed
        },
    )
  }

  /** Uploads the proof of [form] if needed and submits it; says where that left the form. */
  private suspend fun submitProof(form: CompletionUiState, venueId: String): Submitted =
      try {
        proofOf(form)
            ?.let { completionRepository.submit(reservationId, venueId, explorerUid, it) }
            ?.fold(
                { confirmation ->
                  dropReplacedUpload()
                  when (confirmation) {
                    WriteConfirmation.CONFIRMED -> {
                      // The photo is uploaded and its proof saved: the app's copy isn't needed.
                      // If the listener showed it saved first, this doesn't run; discardStale
                      // clears it
                      form.photo?.let { discardPhoto(it) }
                      Submitted(SaveState.Saved(completionId(reservationId)))
                    }
                    // The server may still refuse it, so the copy stays; discardStale clears it
                    WriteConfirmation.QUEUED -> Submitted(SaveState.Idle, sendingLater = true)
                  }
                },
                {
                  Log.w(TAG, "Submitting the completion of $reservationId failed", it)
                  Submitted(SaveState.Failed)
                },
            ) ?: Submitted(SaveState.Failed)
      } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Invalid proof for $reservationId", e)
        Submitted(SaveState.Failed)
      }

  /**
   * Cancels the proof of this reservation that failed to upload from [proofUploadQueue], once a new
   * one is written, even before the server confirms it: Firestore sends a written proof itself, and
   * retrying the old photo would replace the new proof. A cancel that fails is only logged, as the
   * new proof is written all the same.
   */
  private suspend fun dropReplacedUpload() {
    proofUploadQueue.cancel(reservationId).onFailure {
      Log.w(TAG, "Cancelling the replaced proof upload of $reservationId failed", it)
    }
  }

  /** Where a submit left the form: its [saveState], and whether it is [sendingLater]. */
  private data class Submitted(val saveState: SaveState, val sendingLater: Boolean = false)

  /**
   * Ends a submit with [saveState], [locationError] and [sendingLater]. The listener may have shown
   * the completion as saved meanwhile, e.g. when the answer to an earlier submit was lost, or as
   * the proof a teammate sent that the venue approved: this submit then fails as approved, and a
   * retry could only fail again, so what the listener showed stays. A submit the server hasn't
   * confirmed in time may have been confirmed since: the listener showed that already, so the proof
   * is saved at once instead of waiting for a change that never comes.
   */
  private fun finishSubmit(
      saveState: SaveState,
      locationError: CompletionLocationError? = null,
      sendingLater: Boolean = false,
  ) {
    mutableUiState.update {
      when {
        it.saveState is SaveState.Saved -> it
        it.sentByTeammate -> it.copy(saveState = SaveState.Idle, locationError = null)
        else -> {
          val confirmed = sendingLater && seen.isConfirmedProofOf(explorerUid)
          it.copy(
              saveState =
                  if (confirmed) SaveState.Saved(completionId(reservationId)) else saveState,
              locationError = locationError,
              sendingLater = sendingLater && !confirmed,
          )
        }
      }
    }
  }

  /** Whether this is the proof of [explorer] that the server has and the venue hasn't answered. */
  private fun Completion?.isConfirmedProofOf(explorer: String) =
      this != null && explorerUid == explorer && status == CompletionStatus.PENDING && !pendingWrite

  /**
   * Checks a fresh precise device fix against the quest's location, or else the venue's current
   * marker, on every submit attempt.
   */
  private suspend fun locationError(venueId: String, radiusMeters: Int): CompletionLocationError? =
      try {
        val target = questLocation ?: venueRepository.getVenue(venueId)?.location
        val deviceLocation = target?.let { locationRepository.currentPreciseLocation() }
        when {
          target == null || deviceLocation == null -> CompletionLocationError.UNAVAILABLE
          deviceLocation.distanceTo(target) > radiusMeters -> CompletionLocationError.TOO_FAR
          else -> null
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Checking location for $reservationId failed", e)
        CompletionLocationError.UNAVAILABLE
      }

  /** Called when the explorer asks to try again after a failure to load; does nothing otherwise. */
  fun onRetry() {
    if (mutableUiState.value.status != CompletionFormStatus.FAILED) return
    mutableUiState.update { it.copy(status = CompletionFormStatus.LOADING) }
    listen()
  }

  /**
   * The proof for [form], uploading its photo first; null if there is none or the upload failed.
   */
  private suspend fun proofOf(form: CompletionUiState): Proof? =
      when (form.proofType) {
        ProofType.TEXT -> Proof.Text(form.answer.trim())
        ProofType.PHOTO -> form.photo?.let { photoLocation(it) }?.let { Proof.Photo(it) }
        null -> null
      }

  /** Where [photo] is stored: where it was uploaded before, or else uploaded now. */
  private suspend fun photoLocation(photo: Uri): String? {
    uploaded
        ?.takeIf { (uploadedPhoto, _) -> uploadedPhoto == photo }
        ?.let { (_, location) ->
          return location
        }
    return proofPhotoRepository
        .upload(reservationId, photo)
        .onFailure { Log.w(TAG, "Uploading the proof photo of $reservationId failed", it) }
        .getOrNull()
        ?.also { uploaded = photo to it }
  }

  /**
   * Listens to the reservation and, apart from it, to the party's completion, until the ViewModel
   * is cleared or listening to the reservation fails. The quest doesn't change, so it is read once
   * per listening.
   */
  private fun listen() {
    listening?.cancel()
    val quests = mutableMapOf<String, Quest?>()
    listening = viewModelScope.launch {
      launch { listenToCompletions() }
      reservationRepository
          .observeForExplorer(explorerUid)
          .map { reservations ->
            val approved = reservations.approvedReservation(reservationId)
            approved?.let { reservation ->
              if (reservation.questId !in quests) {
                quests[reservation.questId] = questRepository.getQuest(reservation.questId)
              }
              quests[reservation.questId]?.let { quest -> reservation to quest }
            }
          }
          .catch {
            Log.w(TAG, "Loading the reservation $reservationId failed", it)
            mutableUiState.update { state -> state.copy(status = CompletionFormStatus.FAILED) }
          }
          .collect { booked ->
            venueId = booked?.first?.venueId
            questRadiusMeters = booked?.second?.radiusMeters
            questLocation = booked?.second?.location
            mutableUiState.update { state ->
              if (booked == null) {
                state.copy(status = CompletionFormStatus.UNAVAILABLE)
              } else {
                val (_, quest) = booked
                state.copy(
                    status = CompletionFormStatus.READY,
                    questTitle = quest.title,
                    proofType = quest.proofType,
                    requirements = quest.requirements,
                )
              }
            }
          }
    }
  }

  /**
   * Ends a form waiting to send once [proof], the party's completion, is on the server: the
   * explorer's own proof is then saved, or the form unlocks if the venue rejected it. A proof the
   * server doesn't have yet, or another member's, changes nothing.
   */
  private fun settleSendingLater(proof: Completion) {
    if (proof.pendingWrite || proof.explorerUid != explorerUid) return
    mutableUiState.update {
      when {
        !it.sendingLater -> it
        proof.status == CompletionStatus.REJECTED -> it.copy(sendingLater = false)
        else -> it.copy(sendingLater = false, saveState = SaveState.Saved(proof.id))
      }
    }
  }

  /**
   * Shows the reservation as completed once the venue approved its party's completion: as saved if
   * [explorerUid] sent it, or as [CompletionUiState.sentByTeammate] if another member did. A
   * completion still waiting or rejected doesn't lock the form: a new proof replaces it. A form
   * waiting to send ([CompletionUiState.sendingLater]) ends once the server has the explorer's
   * proof: as saved, or unlocked if the venue already rejected it.
   */
  private suspend fun listenToCompletions() {
    val id = completionId(reservationId)
    try {
      completionRepository.observeForReservation(reservationId).collect { completions ->
        val stored = completions.find { it.id == id } ?: return@collect
        seen = stored
        when (stored.status) {
          CompletionStatus.APPROVED -> showApproved(stored.explorerUid, id)
          // A form waiting to send ends once the server has the proof, or the venue rejected it
          CompletionStatus.PENDING,
          CompletionStatus.REJECTED -> settleSendingLater(stored)
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Listening to the completions of $reservationId failed", e)
    }
  }

  /** Shows the party's completion [id], which [sender] sent, as approved by the venue. */
  private fun showApproved(sender: String, id: String) {
    mutableUiState.update {
      when {
        sender == explorerUid -> it.copy(saveState = SaveState.Saved(id))
        // A send in progress ends in finishSubmit; an earlier one's error no longer applies
        it.saveState == SaveState.Saving -> it.copy(sentByTeammate = true)
        else -> it.copy(sentByTeammate = true, saveState = SaveState.Idle, locationError = null)
      }
    }
  }

  companion object {
    private const val TAG = "CompletionViewModel"

    /**
     * Builds the [CompletionViewModel] of the reservation [reservationId] for the explorer
     * [explorerUid], with the app's repositories. The location, photo and connectivity repositories
     * and the upload queue are built from the application, so they never keep a screen in memory.
     */
    fun factory(reservationId: String, explorerUid: String): ViewModelProvider.Factory =
        viewModelFactory {
          initializer {
            val app = this[APPLICATION_KEY]!!
            CompletionViewModel(
                reservationId,
                explorerUid,
                ReservationRepositoryProvider.repository,
                QuestRepositoryProvider.repository,
                VenueRepositoryProvider.repository,
                LocationRepositoryProvider.repository(app),
                CompletionRepositoryProvider.repository,
                ProofPhotoRepositoryProvider.repository(app),
                ConnectivityRepositoryProvider.repository(app),
                ProofUploadQueueProvider.queue(app),
                PhotoFiles(app)::discard,
                PhotoFiles(app)::discardStale,
            )
          }
        }
  }
}

/**
 * The reservation [id] among these, if it is approved, the only status a quest can be completed in.
 */
private fun List<Reservation>.approvedReservation(id: String): Reservation? = find {
  it.id == id
}
    ?.takeIf { it.status == ReservationStatus.APPROVED }
