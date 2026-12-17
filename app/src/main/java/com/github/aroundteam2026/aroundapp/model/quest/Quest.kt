// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

import com.github.aroundteam2026.aroundapp.model.common.Location

/**
 * A quest a venue offers, which explorers complete by visiting it and submitting proof.
 *
 * The repository sets [Quest.id], [Quest.createdAt] and [Quest.updatedAt], overwriting the caller's
 * values; an update also keeps the stored [Quest.venueId]. [QuestLimits] holds the field limits.
 *
 * @property venueId Id of the owning venue, equal to the venue owner's uid.
 * @property radiusMeters How close to [location], or else the venue, a visit counts.
 * @property title Short name shown on the map.
 * @property description What the quest is about.
 * @property requirements What explorers must do to complete it.
 * @property proofType The kind of proof explorers submit.
 * @property minPartySize Smallest party allowed; defaults to a solo visit.
 * @property exactPartySize Whether the venue chose that the party must have exactly [minPartySize]
 *   people, not more. At the maximum size no bigger party can join either, so screens read
 *   [com.github.aroundteam2026.aroundapp.model.party.hasExactPartySize] rather than this.
 * @property location Where explorers go, or null for the venue's location, even after it moves.
 * @property reward What explorers get on completion, or null if nothing.
 * @property status Lifecycle state; explorers only see [QuestStatus.ACTIVE] quests.
 * @property createdAt Creation time, in epoch milliseconds.
 * @property updatedAt Last modification time, in epoch milliseconds.
 * @property pendingWrite Whether the server hasn't confirmed the venue's last write yet, e.g. one
 *   saved offline. Only [QuestRepository.observeQuestsByVenue] sets it; writes ignore it.
 */
data class Quest(
    val id: String,
    val venueId: String,
    val radiusMeters: Int,
    val title: String,
    val description: String,
    val requirements: String,
    val proofType: ProofType,
    val minPartySize: Int = QuestLimits.MIN_PARTY_SIZE,
    val exactPartySize: Boolean = false,
    val location: Location? = null,
    val reward: Reward?,
    val status: QuestStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val pendingWrite: Boolean = false,
)

/** What an explorer gets for completing a quest: a [Discount], a [FreeItem] or [Other]. */
sealed interface Reward {
  /** When the reward stops being valid, in epoch milliseconds, or null if never. */
  val expiresAt: Long?

  /**
   * A discount, e.g. 10 % or 5 CHF off.
   *
   * @property amount Size of the discount in [unit], within the [QuestLimits] discount limits.
   * @property specifics What the discount applies to, or null if not specified.
   */
  data class Discount(
      val amount: Double,
      val unit: DiscountUnit,
      val specifics: String?,
      override val expiresAt: Long? = null,
  ) : Reward

  /**
   * An item given for free, e.g. a coffee.
   *
   * @property name The item.
   * @property specifics Details about the item, or null if not specified.
   */
  data class FreeItem(
      val name: String,
      val specifics: String?,
      override val expiresAt: Long? = null,
  ) : Reward

  /**
   * A reward that is neither a discount nor a free item.
   *
   * @property description The reward itself.
   */
  data class Other(val description: String, override val expiresAt: Long? = null) : Reward
}

/** The unit of a [Reward.Discount] amount. */
enum class DiscountUnit {
  /** A percentage of the price. */
  PERCENT,
  /** An amount in Swiss francs. */
  CHF,
}

/** The kind of proof an explorer submits to complete a quest. */
enum class ProofType {
  /** A photo taken at the venue. */
  PHOTO,
  /** A written answer. */
  TEXT,
}

/** Lifecycle state of a quest. */
enum class QuestStatus {
  /** Being written by the venue; not visible to explorers. */
  DRAFT,
  /** Published and visible to explorers. */
  ACTIVE,
  /** No longer offered; kept for history and not visible to explorers. */
  ARCHIVED,
}
