// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.required
import com.github.aroundteam2026.aroundapp.model.toGeoPoint
import com.github.aroundteam2026.aroundapp.model.toLocation
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import java.util.Date
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await

/**
 * [QuestRepository] backed by the Firestore `quests` collection.
 *
 * Times are stored as `Timestamp`s, a [Location] as a `GeoPoint`, enums by name and a [Reward] as a
 * map whose `type` names its subtype; null fields are omitted and the id is the document's. A
 * document that can't be mapped is logged and skipped, so [getQuest] returns null for it.
 *
 * @param db Firestore client to read from and write to.
 * @param now Clock for `createdAt` and `updatedAt`, in epoch milliseconds.
 */
class QuestRepositoryFirestore(
    private val db: FirebaseFirestore,
    private val now: () -> Long = System::currentTimeMillis,
) : QuestRepository {
  private val quests
    get() = db.collection(QUESTS)

  override fun observeActiveQuests(): Flow<List<Quest>> =
      quests.whereEqualTo(STATUS, QuestStatus.ACTIVE.name).observe()

  override fun observeQuestsByVenue(venueId: String): Flow<List<Quest>> =
      quests.whereEqualTo(VENUE_ID, venueId).observeWithPendingWrites()

  // Equality filters only, so Firestore needs no composite index
  override fun observeActiveQuestsByVenue(venueId: String): Flow<List<Quest>> =
      quests.whereEqualTo(VENUE_ID, venueId).whereEqualTo(STATUS, QuestStatus.ACTIVE.name).observe()

  /**
   * The document is built once the flow is collected, so an id Firestore refuses fails the flow
   * instead of throwing here.
   */
  override fun observeQuest(questId: String): Flow<Quest?> = flow {
    emitAll(quests.document(questId).observe())
  }

  // observeQuests keeps the interface's one listener per quest on purpose: the rules let explorers
  // list only quests that aren't drafts, which a query by id can't promise, so they would refuse it

  override suspend fun getQuest(questId: String): Quest? =
      quests.document(questId).get().await().toQuest()

  /** Doesn't wait for the server, so it also succeeds offline; a later rejection is only logged. */
  override suspend fun createQuest(quest: Quest): Result<String> =
      try {
        val document = quests.document()
        document.set(quest.toFirestore(Timestamp(Date(now())))).addOnFailureListener {
          Log.w(TAG, "Write of quest ${document.id} was rejected", it)
        }
        Result.success(document.id)
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * Sends only the editable fields and `updatedAt`, never `venueId` or `createdAt`. Like
   * [createQuest], it doesn't wait for the server; a later rejection is only logged.
   */
  override suspend fun updateQuest(quest: Quest): Result<Unit> =
      try {
        val document = quests.document(quest.id)
        val fields =
            quest.editableFields() +
                mapOf(
                    LOCATION to (quest.location?.toGeoPoint() ?: FieldValue.delete()),
                    REWARD to (quest.reward?.toFirestore() ?: FieldValue.delete()),
                    UPDATED_AT to Timestamp(Date(now())),
                )
        document.update(fields).addOnFailureListener {
          Log.w(TAG, "Update of quest ${document.id} was rejected", it)
        }
        Result.success(Unit)
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * This query's quests as a flow, for the explorers. It ignores metadata changes, so
   * [Quest.pendingWrite] stays false and a confirmation or change of connectivity doesn't emit.
   */
  private fun Query.observe(): Flow<List<Quest>> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
      if (error != null) {
        close(error)
      } else if (snapshot != null) {
        trySend(snapshot.documents.mapNotNull { it.toQuest() })
      }
    }
    awaitClose { registration.remove() }
  }

  /** This quest as a flow: null while it doesn't exist or can't be read as a quest. */
  private fun DocumentReference.observe(): Flow<Quest?> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
      if (error != null) {
        close(error)
      } else if (snapshot != null) {
        trySend(snapshot.toQuest())
      }
    }
    awaitClose { registration.remove() }
  }

  /**
   * Like [observe], but sets [Quest.pendingWrite] for the venue's own list, emitting again when the
   * server confirms a write. Metadata events that leave the quests equal, such as a change of
   * connectivity, are dropped, so nothing built on this flow starts over for them.
   */
  private fun Query.observeWithPendingWrites(): Flow<List<Quest>> = callbackFlow {
    val registration =
        addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
          if (error != null) {
            close(error)
          } else if (snapshot != null) {
            trySend(
                snapshot.documents.mapNotNull { document ->
                  document.toQuest()?.copy(pendingWrite = document.metadata.hasPendingWrites())
                }
            )
          }
        }
    awaitClose { registration.remove() }
  }
      .distinctUntilChanged()

  /** The document fields for this quest, with [time] as both creation and update time. */
  private fun Quest.toFirestore(time: Timestamp): Map<String, Any> = buildMap {
    put(VENUE_ID, venueId)
    putAll(editableFields())
    location?.let { put(LOCATION, it.toGeoPoint()) }
    reward?.let { put(REWARD, it.toFirestore()) }
    put(CREATED_AT, time)
    put(UPDATED_AT, time)
  }

  /**
   * The fields a venue may change after creation, except the location and the reward, which may be
   * absent.
   */
  private fun Quest.editableFields(): Map<String, Any> = buildMap {
    put(RADIUS_METERS, radiusMeters)
    put(TITLE, title)
    put(DESCRIPTION, description)
    put(REQUIREMENTS, requirements)
    put(PROOF_TYPE, proofType.name)
    put(MIN_PARTY_SIZE, minPartySize)
    put(EXACT_PARTY_SIZE, exactPartySize)
    put(STATUS, status.name)
  }

  private fun Reward.toFirestore(): Map<String, Any> = buildMap {
    when (val reward = this@toFirestore) {
      is Reward.Discount -> {
        put(REWARD_TYPE, DISCOUNT)
        put(REWARD_AMOUNT, reward.amount)
        put(REWARD_UNIT, reward.unit.name)
        reward.specifics?.let { put(REWARD_SPECIFICS, it) }
      }
      is Reward.FreeItem -> {
        put(REWARD_TYPE, FREE_ITEM)
        put(REWARD_NAME, reward.name)
        reward.specifics?.let { put(REWARD_SPECIFICS, it) }
      }
      is Reward.Other -> {
        put(REWARD_TYPE, OTHER)
        put(REWARD_DESCRIPTION, reward.description)
      }
    }
    expiresAt?.let { put(REWARD_EXPIRES_AT, Timestamp(Date(it))) }
  }

  /** Maps this document to a [Quest], or returns null if it is missing or malformed. */
  private fun DocumentSnapshot.toQuest(): Quest? {
    if (!exists()) return null
    return try {
      Quest(
          id = id,
          venueId = required(VENUE_ID) { getString(it) },
          // Absent means the venue's location; a value that isn't a GeoPoint throws, so the quest
          // is skipped rather than shown at the venue
          location = getGeoPoint(LOCATION)?.toLocation(),
          radiusMeters = required(RADIUS_METERS) { getLong(it) }.toInt(),
          title = required(TITLE) { getString(it) },
          description = required(DESCRIPTION) { getString(it) },
          requirements = required(REQUIREMENTS) { getString(it) },
          proofType = ProofType.valueOf(required(PROOF_TYPE) { getString(it) }),
          minPartySize = required(MIN_PARTY_SIZE) { getLong(it) }.toInt(),
          // Quests written before the field existed take any party of at least minPartySize
          exactPartySize = getBoolean(EXACT_PARTY_SIZE) ?: false,
          reward = (get(REWARD) as Map<*, *>?)?.toReward(),
          status = QuestStatus.valueOf(required(STATUS) { getString(it) }),
          createdAt = required(CREATED_AT) { getTimestamp(it) }.toDate().time,
          updatedAt = required(UPDATED_AT) { getTimestamp(it) }.toDate().time,
      )
    } catch (e: Exception) {
      Log.w(TAG, "Skipping malformed quest document $id", e)
      null
    }
  }

  /**
   * Maps this reward map to a [Reward], throwing if its type is missing or unknown, or a field is
   * missing or malformed, so the quest is skipped rather than read without its expiry.
   */
  private fun Map<*, *>.toReward(): Reward {
    val expiresAt = (this[REWARD_EXPIRES_AT] as Timestamp?)?.toDate()?.time
    return when (val type = this[REWARD_TYPE]) {
      DISCOUNT ->
          Reward.Discount(
              amount = (this[REWARD_AMOUNT] as Number).toDouble(),
              unit = DiscountUnit.valueOf(this[REWARD_UNIT] as String),
              specifics = this[REWARD_SPECIFICS] as String?,
              expiresAt = expiresAt,
          )
      FREE_ITEM ->
          Reward.FreeItem(
              name = this[REWARD_NAME] as String,
              specifics = this[REWARD_SPECIFICS] as String?,
              expiresAt = expiresAt,
          )
      OTHER -> Reward.Other(this[REWARD_DESCRIPTION] as String, expiresAt)
      else -> throw IllegalArgumentException("Unknown reward type $type")
    }
  }

  private companion object {
    const val TAG = "QuestRepositoryFirestore"
    const val QUESTS = "quests"

    const val VENUE_ID = "venueId"
    const val LOCATION = "location"
    const val RADIUS_METERS = "radiusMeters"
    const val TITLE = "title"
    const val DESCRIPTION = "description"
    const val REQUIREMENTS = "requirements"
    const val PROOF_TYPE = "proofType"
    const val MIN_PARTY_SIZE = "minPartySize"
    const val EXACT_PARTY_SIZE = "exactPartySize"
    const val REWARD = "reward"
    const val STATUS = "status"
    const val CREATED_AT = "createdAt"
    const val UPDATED_AT = "updatedAt"

    const val REWARD_TYPE = "type"
    const val REWARD_AMOUNT = "amount"
    const val REWARD_UNIT = "unit"
    const val REWARD_NAME = "name"
    const val REWARD_SPECIFICS = "specifics"
    const val REWARD_DESCRIPTION = "description"
    const val REWARD_EXPIRES_AT = "expiresAt"

    const val DISCOUNT = "DISCOUNT"
    const val FREE_ITEM = "FREE_ITEM"
    const val OTHER = "OTHER"
  }
}
