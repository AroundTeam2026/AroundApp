// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.confirmWithin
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
 * [CompletionRepository] backed by the Firestore `completions` collection. Malformed documents are
 * logged and skipped, so [approve] and [reject] treat them as missing.
 *
 * A submission refused after [confirmTimeoutMs], e.g. sent offline while the venue approved the
 * party's proof, is only logged and dropped. Members submitting at once replace each other's
 * pending proof; until the server answers, each device shows its own write.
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
   * A refusal within [confirmTimeoutMs] is the Firestore exception, or an [IllegalStateException]
   * if the server holds the completion approved.
   */
  override suspend fun submit(
      reservationId: String,
      venueId: String,
      explorerUid: String,
      proof: Proof,
      proofId: String,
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
                    PROOF_ID to proofId,
                    STATUS to CompletionStatus.PENDING.name,
                    // The server's time, which the rules require (#755): a phone can't reuse an
                    // old one to replace a proof without the venue being notified
                    SUBMITTED_AT to FieldValue.serverTimestamp(),
                )
            )
        val confirmation =
            try {
              write.confirmWithin(confirmTimeoutMs, TAG, "completion ${document.id}")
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

  /** Checks [reason], then answers the completion with [id]; see [answer]. */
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
   * Writes the venue's answer in a transaction, so [canTransition] is checked against the stored
   * status; fails offline. Only [status] and [rejectReason] change, as the rules require; a null
   * [rejectReason] deletes the stored one. A missing or malformed completion is a
   * [NoSuchElementException], a forbidden change an [IllegalStateException], and a refusal the
   * Firestore exception.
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
   * Listens to this query's completions, leaving out those it can't map; with
   * [MetadataChanges.INCLUDE] it also emits when only a write's confirmation changes. The flow ends
   * with the Firestore exception if the backend stops the listener, e.g. when the rules refuse.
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
    const val PROOF_ID = "proofId"
  }
}
