// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.user

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.required
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await

/**
 * [UserRepository] backed by the Firestore `users` collection, one document per uid.
 *
 * The role is stored as its enum name, omitted while null; malformed documents are logged and read
 * as missing. The rules let any signed-in user get a profile by uid, but not list them, and only
 * its owner write it.
 *
 * @param db Firestore client to read from and write to.
 */
class UserRepositoryFirestore(private val db: FirebaseFirestore) : UserRepository {
  private val users
    get() = db.collection(USERS)

  /**
   * The document is built once the flow is collected, so an id Firestore refuses fails the flow
   * instead of throwing here.
   */
  override fun observeUser(uid: String): Flow<User?> = flow {
    emitAll(users.document(uid).observe())
  }

  override suspend fun getUser(uid: String): User? = users.document(uid).get().await().toUser()

  /**
   * Checks the uid is free and writes in one transaction, so of two creations with the same uid
   * only one succeeds. Needs a connection: a transaction fails while the device is offline.
   */
  override suspend fun createUser(user: User): Result<Unit> =
      write(
          user.uid,
          refusal = { stored ->
            if (stored.exists()) IllegalStateException("User ${user.uid} already exists") else null
          },
      ) { transaction, document ->
        transaction.set(document, user.toFirestore())
      }

  /**
   * Checks the stored role and writes only `role` in one transaction, so of two devices only one
   * succeeds; it fails offline. The role is read on its own, so a profile with other malformed
   * fields still keeps it.
   */
  override suspend fun setRole(uid: String, role: Role): Result<Unit> =
      write(
          uid,
          refusal = { stored ->
            when {
              !stored.exists() -> IllegalArgumentException("No user with uid $uid")
              stored.get(ROLE) != null -> IllegalStateException("User $uid already has a role")
              else -> null
            }
          },
      ) { transaction, document ->
        transaction.update(document, ROLE, role.name)
      }

  /** Checks existence and changes only editable profile fields in one server transaction. */
  override suspend fun updateProfile(
      uid: String,
      displayName: String,
      pictureUrl: String?,
  ): Result<Unit> =
      write(
          uid,
          refusal = { stored ->
            if (!stored.exists()) IllegalArgumentException("No user with uid $uid") else null
          },
      ) { transaction, document ->
        transaction.update(
            document,
            mapOf(
                DISPLAY_NAME to displayName,
                PICTURE_URL to (pictureUrl ?: FieldValue.delete()),
            ),
        )
      }

  /**
   * Reads [uid]'s profile and writes it with [apply] in one transaction, unless [refusal] returns
   * an exception, which the caller then gets unwrapped.
   *
   * A write that lost a race may get `PERMISSION_DENIED` rather than a retry, as the rules check
   * the winner's profile; the profile is then read again and [refusal]'s reason returned, if any.
   */
  private suspend fun write(
      uid: String,
      refusal: (DocumentSnapshot) -> Exception?,
      apply: (Transaction, DocumentReference) -> Unit,
  ): Result<Unit> {
    val document = users.document(uid)
    return try {
      val refused =
          db.runTransaction<Exception?> { transaction ->
                refusal(transaction.get(document)).also {
                  if (it == null) apply(transaction, document)
                }
              }
              .await()
      if (refused == null) Result.success(Unit) else Result.failure(refused)
    } catch (e: CancellationException) {
      throw e
    } catch (e: FirebaseFirestoreException) {
      val lostRace =
          if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) null
          else
              try {
                refusal(document.get(Source.SERVER).await())
              } catch (_: FirebaseFirestoreException) {
                null
              }
      Result.failure(lostRace ?: e)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /** Turns Firestore's callback-style listener into a Flow of this document's profile. */
  private fun DocumentReference.observe(): Flow<User?> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
      if (error != null) {
        close(error)
      } else if (snapshot != null) {
        trySend(snapshot.toUser())
      }
    }
    awaitClose { registration.remove() }
  }

  /** The document fields for this profile, without its uid and its null role. */
  private fun User.toFirestore(): Map<String, Any> = buildMap {
    put(DISPLAY_NAME, displayName)
    pictureUrl?.let { put(PICTURE_URL, it) }
    role?.let { put(ROLE, it.name) }
    put(CREATED_AT, Timestamp(Date(createdAt)))
  }

  /** Maps this document to a [User], or returns null if it is missing or malformed. */
  private fun DocumentSnapshot.toUser(): User? {
    if (!exists()) return null
    return try {
      User(
          uid = id,
          displayName = required(DISPLAY_NAME) { getString(it) },
          pictureUrl = getString(PICTURE_URL),
          role = getString(ROLE)?.let(Role::valueOf),
          createdAt = required(CREATED_AT) { getTimestamp(it) }.toDate().time,
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed user document $id", e)
      null
    }
  }

  private companion object {
    const val TAG = "UserRepositoryFirestore"
    const val USERS = "users"

    const val DISPLAY_NAME = "displayName"
    const val PICTURE_URL = "pictureUrl"
    const val ROLE = "role"
    const val CREATED_AT = "createdAt"
  }
}
