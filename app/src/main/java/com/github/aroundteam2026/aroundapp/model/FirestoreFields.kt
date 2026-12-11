// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.GeoPoint
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads the mandatory [field] of this document with [read], which returns null when the field is
 * absent or of another type. The mappers log and skip a document that lacks one.
 *
 * @throws IllegalArgumentException If [read] returns null.
 */
internal fun <T : Any> DocumentSnapshot.required(
    field: String,
    read: DocumentSnapshot.(String) -> T?,
): T = read(field) ?: throw IllegalArgumentException("Missing field $field")

/** This location as the `GeoPoint` the Firestore mappers store. */
internal fun Location.toGeoPoint(): GeoPoint = GeoPoint(lat, lng)

/** This stored `GeoPoint` as the domain's [Location]. */
internal fun GeoPoint.toLocation(): Location = Location(latitude, longitude)

/**
 * Waits up to [timeoutMs] for the server to answer this write: [WriteConfirmation.CONFIRMED] once
 * it accepts it, else [WriteConfirmation.QUEUED]. A refusal in time throws its exception. A later
 * one is logged under [tag], naming the write [what], and given to [onRefusedLater], since the
 * caller was told the write would be sent (#915).
 *
 * @param onRefusedLater Called, on the main thread, if the server refuses the write after this
 *   returned [WriteConfirmation.QUEUED]; never for a write that is confirmed or refused in time.
 */
internal suspend fun Task<*>.confirmWithin(
    timeoutMs: Long,
    tag: String,
    what: String,
    onRefusedLater: (Exception) -> Unit = {},
): WriteConfirmation {
  // Whether the refusal or the QUEUED answer came first: a refusal that comes second is late
  val answer = AtomicReference(Answer.WAITING)
  addOnFailureListener {
    Log.w(tag, "Write of $what failed", it)
    if (!answer.compareAndSet(Answer.WAITING, Answer.REFUSED)) onRefusedLater(it)
  }
  // A write's await() gives null, so the block's own value marks the answer, not await()'s
  val confirmed =
      withTimeoutOrNull(timeoutMs) {
        await()
        WriteConfirmation.CONFIRMED
      }
  if (confirmed != null) return confirmed
  // Refused between the timeout and here: still in time, so it throws as one refused in time
  if (!answer.compareAndSet(Answer.WAITING, Answer.QUEUED)) throw checkNotNull(exception)
  return WriteConfirmation.QUEUED
}

/** How [confirmWithin]'s write stands: still waiting, reported as queued, or refused first. */
private enum class Answer {
  WAITING,
  QUEUED,
  REFUSED,
}

/**
 * Runs [block], but if the rules refuse it (`PERMISSION_DENIED`), returns what [onRefusal] makes of
 * that refusal instead. Any other failure is thrown.
 */
internal suspend fun <T> catchingRefusal(
    onRefusal: (FirebaseFirestoreException) -> T,
    block: suspend () -> T,
): T =
    try {
      block()
    } catch (e: FirebaseFirestoreException) {
      if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
      onRefusal(e)
    }
