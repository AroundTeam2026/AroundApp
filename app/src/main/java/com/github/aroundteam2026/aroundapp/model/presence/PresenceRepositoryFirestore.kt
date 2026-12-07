// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.contains
import com.github.aroundteam2026.aroundapp.model.required
import com.github.aroundteam2026.aroundapp.model.toGeoPoint
import com.github.aroundteam2026.aroundapp.model.toLocation
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * [PresenceRepository] backed by the Firestore `explorer_presence` collection, one document per
 * explorer under their uid, as `docs/firestore-schema.md` describes.
 *
 * [observeNearby] asks Firestore for the latitude band of the bounds only, since a query can range
 * over one field, and keeps the longitudes and the presences still available in the app, so it
 * needs no composite index. The `cleanUpEndedPresences` Cloud Function deletes ended presences
 * within 5 minutes, and a TTL policy on `availableUntil` does so up to a day late, which keeps the
 * band small. Documents that can't be mapped are logged and skipped. The flows end with the
 * Firestore exception if the backend stops their listener, e.g. when the rules refuse it.
 *
 * @param db Firestore client to read from and write to.
 */
class PresenceRepositoryFirestore(private val db: FirebaseFirestore) : PresenceRepository {
  private val presences
    get() = db.collection(EXPLORER_PRESENCE)

  /**
   * Replaces the explorer's document, with `updatedAt` the server's time as the rules require.
   * Waits for the server, so it doesn't return while the device is offline.
   */
  override suspend fun show(uid: String, location: Location, availableUntil: Long): Result<Unit> =
      attempt {
        presences
            .document(uid)
            .set(
                mapOf(
                    LOCATION to location.roundedForPresence().toGeoPoint(),
                    AVAILABLE_UNTIL to Timestamp(Date(availableUntil)),
                    UPDATED_AT to FieldValue.serverTimestamp(),
                )
            )
            .await()
      }

  /** Deletes the explorer's document, which succeeds when there is none. */
  override suspend fun hide(uid: String): Result<Unit> = attempt {
    presences.document(uid).delete().await()
  }

  override fun observeOwn(uid: String): Flow<ExplorerPresence?> =
      presences.document(uid).snapshots().map { it.toPresence() }.distinctUntilChanged()

  /** Listens to [nearbyQuery], and keeps the presences in [bounds] still available at [now]. */
  override fun observeNearby(bounds: GeoBounds, now: Long): Flow<List<ExplorerPresence>> =
      nearbyQuery(bounds)
          .snapshots()
          .map { snapshot ->
            snapshot.documents
                .mapNotNull { it.toPresence() }
                .filter { it.location in bounds && it.availableUntil > now }
          }
          .distinctUntilChanged()

  /**
   * The presences in the latitude band of [bounds], whatever their longitude, so a phone downloads
   * only those. Firestore orders geopoints by latitude first, so the range from ([GeoBounds.south],
   * -180) to ([GeoBounds.north], 180) is that band. Internal so the emulator test can check what it
   * leaves out.
   */
  internal fun nearbyQuery(bounds: GeoBounds): Query =
      presences
          .whereGreaterThanOrEqualTo(LOCATION, GeoPoint(bounds.south, MIN_LONGITUDE))
          .whereLessThanOrEqualTo(LOCATION, GeoPoint(bounds.north, MAX_LONGITUDE))

  /** Runs [block], returning what it throws as a failure, except a cancellation. */
  private suspend fun attempt(block: suspend () -> Unit): Result<Unit> =
      try {
        Result.success(block())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /** Maps this document to an [ExplorerPresence], or returns null if it is missing or malformed. */
  private fun DocumentSnapshot.toPresence(): ExplorerPresence? {
    if (!exists()) return null
    return try {
      ExplorerPresence(
          uid = id,
          location = required(LOCATION) { getGeoPoint(it) }.toLocation(),
          availableUntil = time(AVAILABLE_UNTIL),
          updatedAt = time(UPDATED_AT),
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed presence ${reference.path}", e)
      null
    }
  }

  /** The time in [field], in epoch milliseconds; a server time not yet set is estimated. */
  private fun DocumentSnapshot.time(field: String): Long =
      required(field) { getTimestamp(it, ServerTimestampBehavior.ESTIMATE) }.toDate().time

  private companion object {
    const val TAG = "PresenceRepositoryFirestore"
    const val EXPLORER_PRESENCE = "explorer_presence"

    const val LOCATION = "location"
    const val AVAILABLE_UNTIL = "availableUntil"
    const val UPDATED_AT = "updatedAt"

    const val MIN_LONGITUDE = -180.0
    const val MAX_LONGITUDE = 180.0
  }
}
