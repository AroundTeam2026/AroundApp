// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

import java.util.concurrent.TimeUnit

/**
 * Tells which of this venue's quest writes on this device the server refused, even after the app
 * was killed, keeping what it learns in [store]. Not thread-safe: use it from the main thread.
 *
 * Firestore lists a write as pending, with the app's `updatedAt`, until the server answers, even
 * across restarts. A refused create then vanishes and a refused edit comes back with its earlier
 * `updatedAt`; a write never listed as pending can't be judged. Each refusal is told once, and
 * writes older than two weeks are forgotten.
 *
 * @param clock The time now, in epoch milliseconds.
 */
class RefusedQuestWrites(
    private val store: RefusedQuestWritesStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
  /** The writes by quest id, until the server confirms them or the venue is told of the refusal. */
  private val writes = mutableMapOf<String, RecordedQuestWrite>()

  init {
    store.all().forEach {
      if (clock() - it.writtenAt > MAX_AGE_MS) store.remove(it.questId) else writes[it.questId] = it
    }
  }

  /** Whether the server refused a quest write that [markReported] hasn't covered yet. */
  val hasUnreportedRefusal: Boolean
    get() = writes.values.any { it.refused }

  /**
   * Judges the writes against the venue's latest [quests]: one listed as pending that is now gone
   * or has another `updatedAt` was refused; one with the same `updatedAt`, no longer pending, was
   * confirmed. Only the Quests tab calls it, with the live listener's latest list: in an older list
   * a quest listed as pending since would read as refused.
   */
  fun hear(quests: List<Quest>) {
    val byId = quests.associateBy { it.id }
    quests.filter { it.pendingWrite }.forEach(::remember)
    for (write in writes.values.filter { !it.refused }) {
      val current = byId[write.questId]
      when {
        current?.pendingWrite == true -> Unit // Not answered yet
        current?.updatedAt == write.updatedAt -> forget(write.questId)
        else -> save(write.copy(refused = true))
      }
    }
  }

  /** Records that the venue was told about the refusals so far, so they aren't told again. */
  fun markReported() {
    writes.values.filter { it.refused }.forEach { forget(it.questId) }
  }

  /** Remembers the quest [pending], or its newer `updatedAt` if it was written again. */
  private fun remember(pending: Quest) {
    val known = writes[pending.id]
    // A refusal not told yet stays, and the write that follows it is remembered afterwards
    if (known == null || (!known.refused && known.updatedAt != pending.updatedAt)) {
      save(RecordedQuestWrite(pending.id, pending.updatedAt, writtenAt = clock()))
    }
  }

  private fun save(write: RecordedQuestWrite) {
    writes[write.questId] = write
    store.put(write)
  }

  private fun forget(questId: String) {
    writes.remove(questId)
    store.remove(questId)
  }

  private companion object {
    /** How long a write is remembered, so one that was never judged doesn't stay for ever. */
    val MAX_AGE_MS = TimeUnit.DAYS.toMillis(14)
  }
}
