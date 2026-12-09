// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

/**
 * A write of the quest [questId] that this device made, first listed as pending with [updatedAt] as
 * the quest's `updatedAt`. [writtenAt] is when that was, in epoch milliseconds, so the write can be
 * forgotten after a while, and [refused] whether the server turned it down since.
 */
data class RecordedQuestWrite(
    val questId: String,
    val updatedAt: Long,
    val writtenAt: Long,
    val refused: Boolean = false,
)

/**
 * What a device remembers of the quest writes of one venue, so a refusal that comes after the app
 * was killed is still told apart. Firestore keeps the write itself across restarts, but leaves no
 * record of a refusal.
 */
interface RefusedQuestWritesStore {
  /** Every write remembered. */
  fun all(): List<RecordedQuestWrite>

  /** Remembers [write], replacing what was remembered for its quest. */
  fun put(write: RecordedQuestWrite)

  /** Forgets the write of the quest [questId]. */
  fun remove(questId: String)
}
