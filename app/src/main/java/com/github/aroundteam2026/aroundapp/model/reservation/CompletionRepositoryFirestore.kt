// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.required
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [CompletionRepository] backed by the Firestore `completions` collection.
 *
 * Documents that cannot be mapped back to a [Completion] are logged and skipped: the `observe*`
 * flows leave them out, and [approve] and [reject] treat them as missing.
 *
 * The security rules let any joined member of an approved reservation create its party's pending
 * completion, and replace it with a new proof while it is pending or rejected; the venue answers
 * it. A submission refused within [confirmTimeoutMs] comes back as a failure, and one refused later
 * is only logged. So when a member submits while offline and the venue approves the party's proof
 * meanwhile, the write that reaches the server afterwards is refused and dropped, while the
 * listeners show the approved one. Two members sending at once replace each other's proof while it
 * is pending; once the venue approved it, the later write is refused the same way. Until then,
 * their device's local copy holds their own write in place of the party's proof.
 *
 * @param db Firestore client to read from and write to.
 * @param confirmTimeoutMs How long [submit] waits for the server, in milliseconds, before it
 *   returns [WriteConfirmation.QUEUED] with the write still queued.
 */
class CompletionRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val confirmTimeoutMs: Long = CONFIRM_TIMEOUT_MS,
) : CompletionRepository {
  private val completions
    get() = db.collection(COMPLETIONS)

  /**
   * Writes the completion under its [completionId] and waits up to [confirmTimeoutMs] for the
   * server's answer.
   *
   * A refusal in that time is returned as the Firestore exception, or as an [IllegalStateException]
   * if the completion is approved, which the rules never let a member replace. Without an answer in
   * time, e.g. while offline, it returns [WriteConfirmation.QUEUED] and a later refusal is only
   * logged; with one, [WriteConfirmation.CONFIRMED]. Errors while issuing the write are returned as
   * a failure too.
   */
  override suspend fun submit(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      proof: Proof,
  ): Result<WriteConfirmation> =
      try {
        val document = completions.document(completionId(reservationId))
        // A plain write, unlike a transaction, works offline, so it doesn't read first: the rules
        // refuse replacing an approved completion, and only then is the document read to tell that
        // refusal apart from the others
        val write =
            document.set(
                mapOf(
                    RESERVATION_ID to reservationId,
                    VENUE_ID to venueId,
                    EXPLORER_UID to explorerUid,
                    proof.toField(),
                    STATUS to CompletionStatus.PENDING.name,
                    // The server's time, which the rules require (#755): a phone can't reuse an
                    // old one to replace a proof without the venue being notified
                    SUBMITTED_AT to FieldValue.serverTimestamp(),
                )
            )
        write.addOnFailureListener { Log.w(TAG, "Write of completion ${document.id} failed", it) }
        val confirmation =
            try {
              // Null when the server hasn't answered in time; a refusal throws
              withTimeoutOrNull(confirmTimeoutMs) {
                write.await()
                WriteConfirmation.CONFIRMED
              } ?: WriteConfirmation.QUEUED
            } catch (e: FirebaseFirestoreException) {
              if (
                  e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                      isApproved(document)
              ) {
                throw IllegalStateException(
                    "Completion ${document.id} can no longer be replaced",
                    e,
                )
              }
              throw e
            }
        Result.success(confirmation)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  override fun observeForVenue(venueId: String): Flow<List<Completion>> =
      completions.whereEqualTo(VENUE_ID, venueId).observe()

  // Metadata-only events that leave the completion equal, such as a change of connectivity, are
  // dropped, so nothing built on this flow starts over for them
  override fun observeForReservation(reservationId: String): Flow<List<Completion>> =
      completions
          .whereEqualTo(RESERVATION_ID, reservationId)
          .observe(MetadataChanges.INCLUDE)
          .distinctUntilChanged()

  /** Answers the completion with [id]; see [answer]. */
  override suspend fun approve(id: String): Result<Unit> =
      answer(id, CompletionStatus.APPROVED, rejectReason = null)

  /**
   * Answers the completion with [id]; see [answer]. A blank or oversized [reason] fails with
   * [IllegalArgumentException] before any request reaches the backend.
   */
  override suspend fun reject(id: String, reason: String): Result<Unit> {
    if (reason.isBlank()) {
      return Result.failure(IllegalArgumentException("A rejection needs a reason"))
    }
    if (reason.length > MAX_REJECT_REASON_LENGTH) {
      return Result.failure(
          IllegalArgumentException(
              "A rejection reason must be at most $MAX_REJECT_REASON_LENGTH characters"
          )
      )
    }
    return answer(id, CompletionStatus.REJECTED, reason)
  }

  /**
   * Whether the server holds [document] approved, or false if it can't tell in [confirmTimeoutMs].
   */
  private suspend fun isApproved(document: DocumentReference): Boolean =
      try {
        withTimeoutOrNull(confirmTimeoutMs) {
          document.get(Source.SERVER).await().getString(STATUS) == CompletionStatus.APPROVED.name
        } == true
      } catch (e: FirebaseFirestoreException) {
        Log.w(TAG, "Reading completion ${document.id} failed", e)
        false
      }

  /**
   * Reads the completion and writes the venue's answer in one transaction, so the transition is
   * checked against the stored status.
   *
   * Only [status] and [rejectReason] are written, which is all the rules let the venue change; a
   * null [rejectReason] deletes the stored one. Needs a connection, as a transaction fails offline.
   *
   * Fails with [NoSuchElementException] if the completion is missing or malformed,
   * [IllegalStateException] if [canTransition] forbids the change, and the Firestore exception if
   * the rules refuse it.
   */
  private suspend fun answer(
      id: String,
      status: CompletionStatus,
      rejectReason: String?,
  ): Result<Unit> =
      try {
        val document = completions.document(id)
        val fields =
            mapOf(STATUS to status.name, REJECT_REASON to (rejectReason ?: FieldValue.delete()))
        // The transaction returns the reason for refusing instead of throwing it, so the caller
        // gets the exact exception rather than one wrapped by Firestore.
        val refusal =
            db.runTransaction<Exception?> { transaction ->
                  val current = transaction.get(document).toCompletion()
                  when {
                    current == null -> NoSuchElementException("No completion with id $id")
                    !canTransition(current.status, status) ->
                        IllegalStateException(
                            "A ${current.status} completion cannot become $status"
                        )
                    else -> {
                      transaction.update(document, fields)
                      null
                    }
                  }
                }
                .await()
        if (refusal == null) Result.success(Unit) else Result.failure(refusal)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * Turns Firestore's callback-style listener into a Kotlin Flow of the completions, leaving out
   * those it can't map, which ViewModels can collect. The flow ends with the Firestore exception if
   * the backend stops the listener, e.g. when the rules refuse the query. With
   * [MetadataChanges.INCLUDE] it also emits when only a write's confirmation changes.
   */
  private fun Query.observe(
      metadata: MetadataChanges = MetadataChanges.EXCLUDE
  ): Flow<List<Completion>> = callbackFlow {
    val registration =
        addSnapshotListener(metadata) { snapshot, error ->
          if (error != null) {
            close(error)
          } else if (snapshot != null) {
            trySend(snapshot.documents.mapNotNull { it.toCompletion() })
          }
        }
    awaitClose { registration.remove() }
  }

  /** The document field that holds this proof. */
  private fun Proof.toField(): Pair<String, String> =
      when (this) {
        is Proof.Photo -> PHOTO_URL to location
        is Proof.Text -> TEXT_ANSWER to answer
      }

  /** Maps this document to a [Completion], or returns null if it is missing or malformed. */
  private fun DocumentSnapshot.toCompletion(): Completion? {
    if (!exists()) return null
    return try {
      Completion(
          id = id,
          reservationId = required(RESERVATION_ID) { getString(it) },
          venueId = required(VENUE_ID) { getString(it) },
          explorerUid = required(EXPLORER_UID) { getString(it) },
          proof = toProof(),
          status = CompletionStatus.valueOf(required(STATUS) { getString(it) }),
          rejectReason = getString(REJECT_REASON),
          // Until the server has the write, the phone's own copy estimates the server's time
          submittedAt =
              required(SUBMITTED_AT) { getTimestamp(it, ServerTimestampBehavior.ESTIMATE) }
                  .toDate()
                  .time,
          pendingWrite = metadata.hasPendingWrites(),
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed completion document $id", e)
      null
    }
  }

  /** Reads the proof of this document, throwing unless it holds exactly one. */
  private fun DocumentSnapshot.toProof(): Proof {
    val photoUrl = getString(PHOTO_URL)
    val textAnswer = getString(TEXT_ANSWER)
    return when {
      photoUrl != null && textAnswer == null -> Proof.Photo(photoUrl)
      textAnswer != null && photoUrl == null -> Proof.Text(textAnswer)
      else -> throw IllegalArgumentException("A completion needs exactly one proof")
    }
  }

  private companion object {
    const val TAG = "CompletionRepositoryFirestore"

    /** Long enough for the server to answer on a slow connection, short for a waiting explorer. */
    const val CONFIRM_TIMEOUT_MS = 5_000L

    const val COMPLETIONS = "completions"

    const val RESERVATION_ID = "reservationId"
    const val VENUE_ID = "venueId"
    const val EXPLORER_UID = "explorerUid"
    const val PHOTO_URL = "photoUrl"
    const val TEXT_ANSWER = "textAnswer"
    const val STATUS = "status"
    const val REJECT_REASON = "rejectReason"
    const val SUBMITTED_AT = "submittedAt"
  }
}
