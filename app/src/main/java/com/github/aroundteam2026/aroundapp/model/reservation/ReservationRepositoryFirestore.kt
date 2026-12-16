// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_CODE_ATTEMPTS
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_CODE_LOOKUPS
import com.github.aroundteam2026.aroundapp.model.party.PartyCodeNotFoundException
import com.github.aroundteam2026.aroundapp.model.party.PartyMemberStatus
import com.github.aroundteam2026.aroundapp.model.party.PartyUserFirestore
import com.github.aroundteam2026.aroundapp.model.party.TooManyPartyCodeLookupsException
import com.github.aroundteam2026.aroundapp.model.party.newPartyCode
import com.github.aroundteam2026.aroundapp.model.party.normalizePartyCode
import com.github.aroundteam2026.aroundapp.model.party.partyMemberId
import com.github.aroundteam2026.aroundapp.model.required
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [ReservationRepository] backed by the Firestore `reservations` collection, with parties in
 * `party_user`, party codes in `party_codes` and each user's rule-limited code lookups in
 * `party_code_lookups`. Malformed documents are logged and skipped, so [updateStatus] treats them
 * as missing. A creation refused after [confirmTimeoutMs] is only logged.
 *
 * @param db Firestore client to read from and write to.
 * @param confirmTimeoutMs How long [createReservation] waits for the server, in milliseconds,
 *   before it returns success with the write still queued.
 * @param newCode Draws a new reservation's party code; tests pass a taken one to cause a collision.
 * @param now Clock used for `createdAt`, in epoch milliseconds.
 */
class ReservationRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val confirmTimeoutMs: Long = CONFIRM_TIMEOUT_MS,
    private val newCode: () -> String = { newPartyCode() },
    private val now: () -> Long = System::currentTimeMillis,
) : ReservationRepository {
  private val reservations
    get() = db.collection(RESERVATIONS)

  private val partyCodes
    get() = db.collection(PARTY_CODES)

  /**
   * Held by each lookup from counting its code to reading it. The rules only let a user read the
   * code they counted last, and refuse a count made from an older one (see [countLookup]). So two
   * lookups that overlap, as when the explorer types a new code while the last one is still looked
   * up, would refuse each other's read or count (#1014). It only orders this device's lookups, as
   * [ReservationRepositoryProvider] shares one repository: the same user looking codes up on two
   * devices at once could still be refused.
   */
  private val lookupLock = Mutex()

  /**
   * Writes the reservation, [creatorUid]'s membership and the party code in one batch, written
   * again under a new id and code after the rules refuse it, at most [MAX_PARTY_CODE_ATTEMPTS]
   * codes in all. The rules don't say why they refuse, and checking whether the code is taken would
   * cost one of the creator's [MAX_PARTY_CODE_LOOKUPS] (#955), so a refusal is taken for a taken
   * code until the last attempt. With about 887 million codes, a refusal of the last one is almost
   * never a taken code: it is returned as the Firestore exception, e.g. if [creatorUid] isn't the
   * signed-in user, and drops the local copy. A refusal after [confirmTimeoutMs], a taken code
   * included, is only logged. When a retry gets no answer in that time, it returns the first
   * refusal: the retry was almost surely refused for the same reason. If the first code was taken
   * after all, the retry's queued write still creates the reservation once sent.
   */
  override suspend fun createReservation(
      reservation: Reservation,
      creatorUid: String,
  ): Result<String> =
      try {
        // One time for every attempt, so the creator stays joined at the reservation's creation
        val time = Timestamp(Date(now()))
        Result.success(createDrawingCodes(reservation, creatorUid, time))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * Like [create] with a new code from [newCode], drawing another after each refusal; throws the
   * refusal of the last of [MAX_PARTY_CODE_ATTEMPTS] codes, and any other failure at once. A retry
   * the server doesn't answer in time throws the first refusal instead of returning its id.
   */
  private suspend fun createDrawingCodes(
      reservation: Reservation,
      creatorUid: String,
      time: Timestamp,
  ): String {
    var attempt = 1
    var refusal: FirebaseFirestoreException? = null
    while (true) {
      val code = newCode()
      val created =
          try {
            create(reservation, creatorUid, time, code)
          } catch (e: FirebaseFirestoreException) {
            if (
                e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                    attempt == MAX_PARTY_CODE_ATTEMPTS
            ) {
              throw e
            }
            Log.i(TAG, "Reservation with party code $code refused, drawing another")
            refusal = e
            attempt++
            continue
          }
      if (!created.confirmed) {
        refusal?.let { throw it }
      }
      return created.id
    }
  }

  /**
   * A reservation [create] wrote under [id]: [confirmed] if the server accepted it in time, false
   * if it hasn't answered yet.
   */
  private data class Created(val id: String, val confirmed: Boolean)

  /**
   * Writes a new reservation's batch with [code], created at [time], and returns it, also when the
   * server hasn't answered within [confirmTimeoutMs]; throws a refusal in that time.
   */
  private suspend fun create(
      reservation: Reservation,
      creatorUid: String,
      time: Timestamp,
      code: String,
  ): Created {
    val document = reservations.document()
    val write =
        db.batch()
            .set(document, reservation.toFirestore(time, code))
            .set(
                db.collection(PartyUserFirestore.COLLECTION)
                    .document(partyMemberId(document.id, creatorUid)),
                PartyUserFirestore.joinedMembership(document.id, creatorUid, time),
            )
            .set(partyCodes.document(code), mapOf(CODE_RESERVATION_ID to document.id))
            .commit()
    write.addOnFailureListener { Log.w(TAG, "Write of reservation ${document.id} failed", it) }
    // A refusal throws; null when the server hasn't answered in time
    val answered =
        withTimeoutOrNull(confirmTimeoutMs) {
          write.await()
          true
        } ?: false
    return Created(document.id, answered)
  }

  /**
   * Reads the normalized [code]'s `party_codes` document from the server. A missing document or
   * reservation id is a [PartyCodeNotFoundException]; a failed read is the Firestore exception.
   */
  override suspend fun findReservationIdByCode(code: String): Result<String> =
      try {
        val normalized = normalizePartyCode(code) ?: throw PartyCodeNotFoundException(code)
        val id =
            readCode(normalized).getString(CODE_RESERVATION_ID)
                ?: throw PartyCodeNotFoundException(normalized)
        Result.success(id)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * Counts [code] as a lookup of the signed-in user, which the rules ask for first, then reads its
   * `party_codes` document from the server, one lookup at a time under [lookupLock]. A cancelled
   * lookup still finishes first, since its count reaches the server anyway.
   */
  private suspend fun readCode(code: String): DocumentSnapshot = lookupLock.withLock {
    withContext(NonCancellable) {
      countLookup(code)
      partyCodes.document(code).get(Source.SERVER).await()
    }
  }

  /**
   * Counts [code] in the signed-in user's `party_code_lookups` document, in a transaction that adds
   * one to the count it reads. If another count lands in between, the rules refuse this one, which
   * the transaction doesn't retry, so [readCode] runs one count at a time. Past
   * [MAX_PARTY_CODE_LOOKUPS] it starts a new window, which the rules refuse until an hour after the
   * current one began: a [TooManyPartyCodeLookupsException]. Fails without a signed-in user or a
   * connection.
   */
  private suspend fun countLookup(code: String) {
    val uid =
        FirebaseAuth.getInstance(db.app).currentUser?.uid
            ?: throw IllegalStateException("Looking up a party code needs a signed-in user")
    val document = db.collection(PARTY_CODE_LOOKUPS).document(uid)
    var isWindowFull = false
    try {
      db.runTransaction { transaction ->
            val count = transaction.get(document).getLong(LOOKUP_COUNT)
            isWindowFull = count != null && count >= MAX_PARTY_CODE_LOOKUPS
            if (count != null && !isWindowFull) {
              transaction.update(document, mapOf(LOOKUP_CODE to code, LOOKUP_COUNT to count + 1))
            } else {
              val start =
                  mapOf(LOOKUP_COUNT to 1, LOOKUP_WINDOW_START to FieldValue.serverTimestamp())
              transaction.set(document, start + (LOOKUP_CODE to code))
            }
          }
          .await()
    } catch (e: FirebaseFirestoreException) {
      if (isWindowFull && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        throw TooManyPartyCodeLookupsException()
      }
      throw e
    }
  }

  /**
   * Reads the reservation's document, with its stored `joinedCount`, from the server. One without
   * `joinedCount` counts as malformed; a failed read is the Firestore exception.
   */
  override suspend fun getPartyPreview(reservationId: String): Result<PartyPreview> =
      try {
        val document = reservations.document(reservationId).get(Source.SERVER).await()
        val reservation =
            document.toReservation()
                ?: throw NoSuchElementException("No reservation with id $reservationId")
        Result.success(
            PartyPreview(
                reservation,
                // A party always has its creator, so a missing count is malformed, like any field
                document.getLong(PartyUserFirestore.JOINED_COUNT)?.toInt()
                    ?: throw NoSuchElementException(
                        "Reservation $reservationId has no joinedCount"
                    ),
            )
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  override fun observeForVenue(venueId: String): Flow<List<Reservation>> =
      reservations.whereEqualTo(VENUE_ID, venueId).observe { it.toReservation() }

  /**
   * Listens to [uid]'s joined memberships and each one's reservation, since the rules let an
   * explorer get a reservation by id but not list them. The flow fails if the memberships' listener
   * stops; a reservation that is missing or can't be read is left out, e.g. a refused new one whose
   * listener fails just before its membership disappears.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeForExplorer(uid: String): Flow<List<Reservation>> =
      db.collection(PartyUserFirestore.COLLECTION)
          .whereEqualTo(PartyUserFirestore.UID, uid)
          .whereEqualTo(PartyUserFirestore.STATUS, PartyMemberStatus.JOINED.name)
          .observe { PartyUserFirestore.toPartyMember(it)?.reservationId }
          .flatMapLatest { ids ->
            if (ids.isEmpty()) {
              flowOf(emptyList())
            } else {
              combine(ids.distinct().map { reservations.document(it).observe() }) {
                it.filterNotNull()
              }
            }
          }

  /**
   * Runs in a transaction, so [canTransition] is checked against the stored status; it fails
   * offline. Writes only `status`, and on approval `approvedAt` with the server's time: all the
   * rules let anyone change.
   *
   * Fails with [NoSuchElementException] if the reservation is missing or malformed,
   * [IllegalStateException] if the change is forbidden, or the Firestore exception if refused.
   */
  override suspend fun updateStatus(id: String, status: ReservationStatus): Result<Unit> =
      try {
        val document = reservations.document(id)
        // The transaction returns the reason for refusing instead of throwing it, so the caller
        // gets the exact exception rather than one wrapped by Firestore.
        val refusal =
            db.runTransaction<Exception?> { transaction ->
                  val current = transaction.get(document).toReservation()
                  when {
                    current == null -> NoSuchElementException("No reservation with id $id")
                    !canTransition(current.status, status) ->
                        IllegalStateException("${current.status} cannot become $status")
                    else -> {
                      transaction.update(document, statusChange(status))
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

  /** The fields that move a reservation to [status]: approving also stores when. */
  private fun statusChange(status: ReservationStatus): Map<String, Any> = buildMap {
    put(STATUS, status.name)
    if (status == ReservationStatus.APPROVED) put(APPROVED_AT, FieldValue.serverTimestamp())
  }

  /**
   * Listens to this query, mapping documents with [read] and leaving out nulls. The flow ends with
   * the Firestore exception if the backend stops the listener, e.g. when the rules refuse.
   */
  private fun <T : Any> Query.observe(read: (DocumentSnapshot) -> T?): Flow<List<T>> =
      callbackFlow {
        val registration = addSnapshotListener { snapshot, error ->
          if (error != null) {
            close(error)
          } else if (snapshot != null) {
            trySend(snapshot.documents.mapNotNull(read))
          }
        }
        awaitClose { registration.remove() }
      }

  /**
   * Listens to this reservation: emits it, or null while it is missing or malformed, and again when
   * the server confirms a write ([Reservation.pendingWrite]); other metadata-only events are
   * dropped, so nothing built on it restarts. If the listener stops, it emits null and ends.
   */
  private fun DocumentReference.observe(): Flow<Reservation?> = callbackFlow {
    val registration =
        addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
          if (error != null) {
            Log.w(TAG, "Listening to reservation $id failed", error)
            trySend(null)
            close()
          } else {
            trySend(snapshot?.toReservation())
          }
        }
    awaitClose { registration.remove() }
  }
      .distinctUntilChanged()

  /**
   * The fields of a new reservation with [partyCode]: always [ReservationStatus.PENDING], the only
   * status the rules let an explorer create, and one joined member, the creator, whose membership
   * is in the same batch.
   */
  private fun Reservation.toFirestore(createdAt: Timestamp, partyCode: String): Map<String, Any> =
      mapOf(
          QUEST_ID to questId,
          VENUE_ID to venueId,
          SLOT_START to Timestamp(Date(slotStart)),
          STATUS to ReservationStatus.PENDING.name,
          CREATED_AT to createdAt,
          EXPLORER_NAME to explorerName,
          PartyUserFirestore.JOINED_COUNT to 1,
          PARTY_CODE to partyCode,
      )

  /** Maps this document to a [Reservation], or returns null if it is missing or malformed. */
  private fun DocumentSnapshot.toReservation(): Reservation? {
    if (!exists()) return null
    return try {
      Reservation(
          id = id,
          questId = required(QUEST_ID) { getString(it) },
          venueId = required(VENUE_ID) { getString(it) },
          slotStart = required(SLOT_START) { getTimestamp(it) }.toDate().time,
          status = ReservationStatus.valueOf(required(STATUS) { getString(it) }),
          createdAt = required(CREATED_AT) { getTimestamp(it) }.toDate().time,
          // Reservations made before the name was stored have none: show them, unnamed
          explorerName = getString(EXPLORER_NAME) ?: "",
          // Reservations made before party codes have none
          partyCode = getString(PARTY_CODE),
          // Absent until approved, and if approved by an app version up to v0.1.5
          approvedAt = getTimestamp(APPROVED_AT)?.toDate()?.time,
          pendingWrite = metadata.hasPendingWrites(),
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed reservation document $id", e)
      null
    }
  }

  private companion object {
    const val TAG = "ReservationRepositoryFirestore"

    /** Long enough for the server to answer on a slow connection, short for a waiting explorer. */
    const val CONFIRM_TIMEOUT_MS = 5_000L

    const val RESERVATIONS = PartyUserFirestore.RESERVATIONS
    const val PARTY_CODES = "party_codes"

    /** The field of a `party_codes` document holding the id of the code's reservation. */
    const val CODE_RESERVATION_ID = "reservationId"

    /** Each user's party code lookups, under their uid; see `party_code_lookups` in the rules. */
    const val PARTY_CODE_LOOKUPS = "party_code_lookups"
    const val LOOKUP_CODE = "code"
    const val LOOKUP_COUNT = "count"
    const val LOOKUP_WINDOW_START = "windowStart"

    const val QUEST_ID = "questId"
    const val VENUE_ID = "venueId"
    const val SLOT_START = "slotStart"
    const val STATUS = "status"
    const val CREATED_AT = "createdAt"
    const val EXPLORER_NAME = "explorerName"
    const val PARTY_CODE = "partyCode"
    const val APPROVED_AT = "approvedAt"
  }
}
