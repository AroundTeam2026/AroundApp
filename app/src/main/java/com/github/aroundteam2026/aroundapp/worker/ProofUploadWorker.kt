// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.worker

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.party.isJoined
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.isRulesRefusal
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Sends a photo proof once the device is online, even if the app was closed meanwhile (#406): it
 * uploads the copy [PhotoFiles] keeps in app storage (#412) through [ProofPhotoRepository], submits
 * the proof with the photo's `gs://` location through [CompletionRepository], then deletes the
 * copy. The upload queue (#538) enqueues it with [buildRequest].
 *
 * Before uploading, it reads the reservation through [ReservationRepository] and the sender's
 * membership through [PartyRepository]: if the reservation is no longer
 * [ReservationStatus.APPROVED], e.g. its creator cancelled it from another phone, or the sender
 * left its party, the proof isn't needed anymore (#745). The run then deletes the copy and stops
 * with [ERROR_NO_LONGER_NEEDED], without uploading. A failed read is retried like a failed upload;
 * a reservation that is missing or malformed stops at once with [ERROR_INVALID], since reservations
 * are never deleted.
 *
 * A failure that can pass, such as a lost connection or a timeout, is retried with backoff, for at
 * most [MAX_ATTEMPTS] runs. One that would fail the same way on every run stops at once: a refusal
 * by the security rules, a copy that is gone, input the repositories reject, or a completion the
 * venue already approved. A failed run's output holds one of the `ERROR_*` codes under [KEY_ERROR].
 *
 * The copy is only deleted once its proof is submitted, so a failed run leaves it for the next one.
 * [PhotoFiles.discardStale] leaves it alone while its proof is queued or failed, and deletes it
 * once it no longer is, if no run succeeded (#615). A photo can't be replaced, so a run whose
 * upload worked but whose submission didn't leaves that upload unused, as
 * [ProofPhotoRepository.upload] describes; the next run uploads the photo again.
 *
 * Only a submission the server confirmed ([WriteConfirmation.CONFIRMED]) deletes the copy and
 * succeeds. One it hasn't confirmed in time ([WriteConfirmation.QUEUED]), e.g. on a weak
 * connection, may still be refused, so the copy stays: the run is retried while attempts are left,
 * and the next one submits again. On the last attempt the run succeeds anyway, without deleting the
 * copy: Firestore keeps the write and sends it later, and [PhotoFiles.discardStale] deletes the
 * copy.
 *
 * @param photos Uploads the photo.
 * @param completions Submits the proof.
 * @param reservations Reads whether the reservation is still approved.
 * @param parties Reads whether the sender is still in the reservation's party.
 * @param discard Deletes the kept copy once the server confirmed its proof.
 */
class ProofUploadWorker(
    context: Context,
    params: WorkerParameters,
    private val photos: ProofPhotoRepository,
    private val completions: CompletionRepository,
    private val reservations: ReservationRepository,
    private val parties: PartyRepository,
    private val discard: suspend (Uri) -> Boolean,
) : CoroutineWorker(context, params) {

  /** The constructor WorkManager's default factory calls: the app's own repositories. */
  constructor(
      context: Context,
      params: WorkerParameters,
  ) : this(
      context,
      params,
      ProofPhotoRepositoryProvider.repository(context),
      CompletionRepositoryProvider.repository,
      ReservationRepositoryProvider.repository,
      PartyRepositoryProvider.repository,
      PhotoFiles(context)::discard,
  )

  override suspend fun doWork(): Result {
    val reservationId = inputData.getString(KEY_RESERVATION_ID)
    val venueId = inputData.getString(KEY_VENUE_ID)
    val explorerUid = inputData.getString(KEY_EXPLORER_UID)
    val photo = inputData.getString(KEY_PHOTO)?.takeIf { it.isNotBlank() }?.toUri()
    if (reservationId == null || venueId == null || explorerUid == null || photo == null) {
      return failure(ERROR_BAD_INPUT)
    }

    // The kept copy's unique file name (see KEY_PHOTO); retries keep that copy, so its id too
    val proofId = photo.lastPathSegment ?: return failure(ERROR_BAD_INPUT)

    val needed =
        isStillNeeded(reservationId, explorerUid).getOrElse {
          // Reservations are never deleted, so a missing or unreadable one stays so on every run
          if (it is NoSuchElementException) return failure(ERROR_INVALID)
          return retryOrStop(it, ERROR_CHECK)
        }
    if (!needed) {
      discard(photo)
      return failure(ERROR_NO_LONGER_NEEDED)
    }

    val location =
        photos.upload(reservationId, photo).getOrElse {
          return retryOrStop(it, ERROR_UPLOAD)
        }
    val confirmation =
        completions
            .submit(
                reservationId,
                venueId,
                explorerUid,
                Proof.Photo(location),
                proofId = proofId,
            )
            .getOrElse {
              // CompletionRepository.submit's way of saying the venue already approved the
              // completion
              if (it is IllegalStateException) return failure(ERROR_ALREADY_APPROVED)
              return retryOrStop(it, ERROR_SUBMIT)
            }
    val sent = Result.success(workDataOf(KEY_LOCATION to location))
    return when (confirmation) {
      WriteConfirmation.CONFIRMED -> {
        discard(photo)
        sent
      }
      // The server may still refuse it, so the copy stays for the next run or discardStale
      WriteConfirmation.QUEUED -> if (runAttemptCount + 1 >= MAX_ATTEMPTS) sent else Result.retry()
    }
  }

  /**
   * Whether [reservationId] still needs [explorerUid]'s proof: it is still
   * [ReservationStatus.APPROVED] and [explorerUid] is still joined in its party.
   *
   * The status is read from the server, but the membership may come from the listener's cache. If
   * [explorerUid] withdrew on another device, this may still answer true, and the proof is uploaded
   * for the venue to review. That needs the same account on two devices with an upload pending, so
   * it's left as is.
   *
   * @return the answer, or the failure of either read.
   */
  private suspend fun isStillNeeded(
      reservationId: String,
      explorerUid: String,
  ): kotlin.Result<Boolean> =
      try {
        val reservation = reservations.getPartyPreview(reservationId).getOrThrow().reservation
        kotlin.Result.success(
            reservation.status == ReservationStatus.APPROVED &&
                parties.observeMembers(reservationId).first().any {
                  it.uid == explorerUid && it.isJoined
                }
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        kotlin.Result.failure(e)
      }

  /**
   * A failure with the reason if [error] would fail the same way on every run; otherwise a retry,
   * until the last attempt, which fails with [lastAttemptCode].
   */
  private fun retryOrStop(error: Throwable, lastAttemptCode: String): Result =
      when {
        isRulesRefusal(error) -> failure(ERROR_REFUSED)
        error is FileNotFoundException -> failure(ERROR_PHOTO_MISSING)
        error is IllegalArgumentException -> failure(ERROR_INVALID)
        runAttemptCount + 1 >= MAX_ATTEMPTS -> failure(lastAttemptCode)
        else -> Result.retry()
      }

  private fun failure(code: String) = Result.failure(workDataOf(KEY_ERROR to code))

  companion object {
    /** Input: id of the approved reservation the photo proves. */
    const val KEY_RESERVATION_ID = "reservation_id"

    /** Input: id of the venue that owns the reservation's quest. */
    const val KEY_VENUE_ID = "venue_id"

    /** Input: uid of the party member sending the proof. */
    const val KEY_EXPLORER_UID = "explorer_uid"

    /**
     * Input: the kept copy, as the `file://` [Uri] [PhotoFiles.shrink] returns, as a string. Its
     * last path segment is the proof's id (#766), so it must be unique per proof.
     */
    const val KEY_PHOTO = "photo"

    /** Output of a success: the photo's `gs://` location, as [Proof.Photo] stores it. */
    const val KEY_LOCATION = "location"

    /** Output of a failure: one of the `ERROR_*` codes below. */
    const val KEY_ERROR = "error"

    /** An input is missing. */
    const val ERROR_BAD_INPUT = "bad_input"

    /**
     * A repository rejected the input, e.g. an invalid reservation id or a photo too large, or the
     * reservation is missing or malformed.
     */
    const val ERROR_INVALID = "invalid"

    /** The kept copy can no longer be read. */
    const val ERROR_PHOTO_MISSING = "photo_missing"

    /** The security rules refused the upload or the submission. */
    const val ERROR_REFUSED = "refused"

    /** The venue already approved the party's completion, which is final. */
    const val ERROR_ALREADY_APPROVED = "already_approved"

    /** The reservation was cancelled, or the sender left its party: no proof is needed anymore. */
    const val ERROR_NO_LONGER_NEEDED = "no_longer_needed"

    /** Reading the reservation or the sender's membership still failed on the last attempt. */
    const val ERROR_CHECK = "check_failed"

    /** The upload still failed on the last attempt. */
    const val ERROR_UPLOAD = "upload_failed"

    /** The submission still failed on the last attempt. */
    const val ERROR_SUBMIT = "submit_failed"

    /** Tag of every proof upload, to observe them all. */
    const val TAG = "proof-upload"

    /** Starts each [uniqueWorkName], which [reservationIdOf] reads back. */
    private const val UNIQUE_NAME_PREFIX = "$TAG:"

    /** Starts the tag naming an upload's photo, which [photoOf] reads back. */
    private const val PHOTO_TAG_PREFIX = "$TAG-photo:"

    /** Starts the tag naming an upload's venue, which [venueIdOf] reads back. */
    private const val VENUE_TAG_PREFIX = "$TAG-venue:"

    /** Starts the tag naming an upload's sender, which [explorerUidOf] reads back. */
    private const val EXPLORER_TAG_PREFIX = "$TAG-explorer:"

    /** How many runs a failure that can pass gets before the work fails. */
    const val MAX_ATTEMPTS = 5

    /**
     * Name to enqueue the upload of [reservationId]'s proof under as unique work: a party has one
     * completion per reservation, so one upload per reservation is pending at a time.
     */
    fun uniqueWorkName(reservationId: String): String = "$UNIQUE_NAME_PREFIX$reservationId"

    /**
     * The id of the reservation whose upload [tag] names, or null if it names none. [buildRequest]
     * tags each upload with its [uniqueWorkName], since WorkManager doesn't report a work's input.
     */
    fun reservationIdOf(tag: String): String? = valueOf(tag, UNIQUE_NAME_PREFIX)

    /**
     * The photo whose upload [tag] names, or null if it names none, so a replaced upload's copy can
     * be deleted.
     */
    fun photoOf(tag: String): Uri? = valueOf(tag, PHOTO_TAG_PREFIX)?.toUri()

    /**
     * The id of the venue whose upload [tag] names, or null if it names none, so a failed upload
     * can be queued again.
     */
    fun venueIdOf(tag: String): String? = valueOf(tag, VENUE_TAG_PREFIX)

    /**
     * The uid of the explorer whose upload [tag] names, or null if it names none, so a failed
     * upload can be queued again.
     */
    fun explorerUidOf(tag: String): String? = valueOf(tag, EXPLORER_TAG_PREFIX)

    /**
     * What follows [prefix] in [tag], or null if [tag] doesn't start with it or holds nothing more.
     */
    private fun valueOf(tag: String, prefix: String): String? =
        tag.removePrefix(prefix).takeIf { it != tag && it.isNotEmpty() }

    /**
     * The work that sends [photo], a copy [PhotoFiles] keeps, as the proof of the reservation
     * [reservationId]. It waits for a network connection and retries with exponential backoff, and
     * is tagged with [TAG], its [uniqueWorkName], its photo, its venue and its sender.
     */
    fun buildRequest(
        reservationId: String,
        venueId: String,
        explorerUid: String,
        photo: Uri,
    ): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<ProofUploadWorker>()
            .setInputData(
                workDataOf(
                    KEY_RESERVATION_ID to reservationId,
                    KEY_VENUE_ID to venueId,
                    KEY_EXPLORER_UID to explorerUid,
                    KEY_PHOTO to photo.toString(),
                )
            )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            .addTag(TAG)
            .addTag(uniqueWorkName(reservationId))
            .addTag("$PHOTO_TAG_PREFIX$photo")
            .addTag("$VENUE_TAG_PREFIX$venueId")
            .addTag("$EXPLORER_TAG_PREFIX$explorerUid")
            .build()
  }
}
