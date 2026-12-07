// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [PartyRepository] backed by the Firestore `party_user` collection, one document per membership
 * under its [partyMemberId].
 *
 * Documents that cannot be mapped back to a [PartyMember] are logged and skipped: [observeMembers]
 * leaves them out, and [withdraw] treats them as missing.
 *
 * The security rules let an explorer join a pending reservation as themselves while it has fewer
 * joined members than the [partyCapacity] of its quest, and only the member withdraw, as
 * [PartyRepository.withdraw] says. Joining and withdrawing move the reservation's joined count in
 * the same write, which is how the rules cap the party.
 *
 * @param db Firestore client to read from and write to.
 * @param confirmTimeoutMs How long [join] waits for the server to confirm the write, in
 *   milliseconds, before it returns success with the write still queued.
 * @param now Clock used for `joinedAt` and `updatedAt`, in epoch milliseconds.
 */
class PartyRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val confirmTimeoutMs: Long = CONFIRM_TIMEOUT_MS,
    private val now: () -> Long = System::currentTimeMillis,
) : PartyRepository {
  private val members
    get() = db.collection(PartyUserFirestore.COLLECTION)

  private fun reservation(reservationId: String) =
      db.collection(PartyUserFirestore.RESERVATIONS).document(reservationId)

  /**
   * Writes the membership and adds 1 to the reservation's joined count in one batch, and waits up
   * to [confirmTimeoutMs] for the server's answer, like
   * `ReservationRepositoryFirestore.createReservation`: a refusal in that time is returned as the
   * Firestore exception (`PERMISSION_DENIED`), which is also what joining twice or a full party
   * gives, since the second write is an update the rules refuse. Without an answer in time, e.g.
   * while offline, it returns [WriteConfirmation.QUEUED] and the write stays queued.
   */
  override suspend fun join(reservationId: String, uid: String): Result<WriteConfirmation> =
      try {
        val id = partyMemberId(reservationId, uid)
        val time = Timestamp(Date(now()))
        val write =
            db.batch()
                .set(
                    members.document(id),
                    PartyUserFirestore.joinedMembership(reservationId, uid, time),
                )
                .update(
                    reservation(reservationId),
                    PartyUserFirestore.JOINED_COUNT,
                    FieldValue.increment(1),
                )
                .commit()
        write.addOnFailureListener { Log.w(TAG, "Write of membership $id failed", it) }
        // Null when the server hasn't answered in time; a refusal throws
        val answered =
            withTimeoutOrNull(confirmTimeoutMs) {
              write.await()
              true
            } == true
        Result.success(if (answered) WriteConfirmation.CONFIRMED else WriteConfirmation.QUEUED)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * Reads the membership and withdraws it in one transaction, so [canTransition] is checked against
   * the stored status, and takes 1 off the reservation's joined count in the same transaction.
   * Needs a connection: a transaction fails while the device is offline.
   *
   * Fails with [NoSuchElementException] if the membership is malformed, with
   * [IllegalStateException] if it is already withdrawn, and with the Firestore exception if the
   * rules refuse it, as for the creator or a member whose party sent its proof. A missing
   * membership is refused too: the read rule cannot evaluate a missing document, so the server
   * answers `PERMISSION_DENIED`.
   */
  override suspend fun withdraw(reservationId: String, uid: String): Result<Unit> =
      try {
        val document = members.document(partyMemberId(reservationId, uid))
        // The transaction returns the reason for refusing instead of throwing it, so the caller
        // gets the exact exception rather than one wrapped by Firestore.
        val refusal =
            db.runTransaction<Exception?> { transaction ->
                  val current = PartyUserFirestore.toPartyMember(transaction.get(document))
                  when {
                    current == null -> NoSuchElementException("No membership ${document.id}")
                    !canTransition(current.status, PartyMemberStatus.WITHDRAWN) ->
                        IllegalStateException("$uid already withdrew from $reservationId")
                    else -> {
                      transaction.update(
                          document,
                          mapOf(
                              PartyUserFirestore.STATUS to PartyMemberStatus.WITHDRAWN.name,
                              PartyUserFirestore.UPDATED_AT to Timestamp(Date(now())),
                          ),
                      )
                      transaction.update(
                          reservation(reservationId),
                          PartyUserFirestore.JOINED_COUNT,
                          FieldValue.increment(-1),
                      )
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

  override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = callbackFlow {
    val registration =
        members
            .whereEqualTo(PartyUserFirestore.RESERVATION_ID, reservationId)
            .addSnapshotListener { snapshot, error ->
              if (error != null) {
                close(error)
              } else if (snapshot != null) {
                trySend(snapshot.documents.mapNotNull(PartyUserFirestore::toPartyMember))
              }
            }
    awaitClose { registration.remove() }
  }

  /**
   * Queries the membership by its owner rather than reading its document: the rules can't evaluate
   * the read of a missing membership and refuse it, which a refused join leaves missing. The rules
   * allow this query, since every membership it can match is [uid]'s. Metadata-only events that
   * leave the membership equal are dropped.
   */
  override fun observeMembership(reservationId: String, uid: String): Flow<PartyMember?> =
      callbackFlow {
        val registration =
            members
                .whereEqualTo(PartyUserFirestore.UID, uid)
                .whereEqualTo(PartyUserFirestore.RESERVATION_ID, reservationId)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                  if (error != null) {
                    close(error)
                  } else if (snapshot != null) {
                    val document = snapshot.documents.firstOrNull()
                    trySend(
                        document?.let { doc ->
                          PartyUserFirestore.toPartyMember(doc)
                              ?.copy(pendingWrite = doc.metadata.hasPendingWrites())
                        }
                    )
                  }
                }
        awaitClose { registration.remove() }
      }
      .distinctUntilChanged()

  private companion object {
    const val TAG = "PartyRepositoryFirestore"

    /** Long enough for the server to answer on a slow connection, short for a waiting explorer. */
    const val CONFIRM_TIMEOUT_MS = 5_000L
  }
}
