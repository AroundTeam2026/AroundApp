// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.quest.RecordedQuestWrite
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWritesStore
import com.github.aroundteam2026.aroundapp.model.reservation.RecordedWrite
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWritesStore

/**
 * The refused writes of a tutorial's users, kept in memory only, so a tutorial never reads or marks
 * the real ones. Each user's is shared by every screen until it is forgotten.
 *
 * @param now The world's clock, in epoch milliseconds.
 */
class SandboxRefusals(private val now: () -> Long) {
  private val ofExplorers = mutableMapOf<String, RefusedWrites>()
  private val ofVenues = mutableMapOf<String, RefusedQuestWrites>()

  /** The refused writes of the explorer [explorerUid]. */
  fun ofExplorer(explorerUid: String): RefusedWrites =
      ofExplorers.getOrPut(explorerUid) { RefusedWrites(InMemoryRefusedWritesStore()) }

  /** The refused quest writes of the venue [venueUid]. */
  fun ofVenue(venueUid: String): RefusedQuestWrites =
      ofVenues.getOrPut(venueUid) { RefusedQuestWrites(InMemoryRefusedQuestWritesStore(), now) }

  /** Forgets the refused writes of the explorer [explorerUid]. */
  fun forgetExplorer(explorerUid: String) {
    ofExplorers.remove(explorerUid)
  }

  /** Forgets the refused quest writes of the venue [venueUid]. */
  fun forgetVenue(venueUid: String) {
    ofVenues.remove(venueUid)
  }
}

/** [RefusedWritesStore] that lasts as long as the tutorial. */
private class InMemoryRefusedWritesStore : RefusedWritesStore {
  private val writes = mutableMapOf<String, RecordedWrite>()

  override fun all(): List<RecordedWrite> = writes.values.toList()

  override fun put(write: RecordedWrite) {
    writes[write.reservationId] = write
  }

  override fun remove(reservationId: String) {
    writes.remove(reservationId)
  }

  override fun clear() = writes.clear()
}

/** [RefusedQuestWritesStore] that lasts as long as the tutorial. */
private class InMemoryRefusedQuestWritesStore : RefusedQuestWritesStore {
  private val writes = mutableMapOf<String, RecordedQuestWrite>()

  override fun all(): List<RecordedQuestWrite> = writes.values.toList()

  override fun put(write: RecordedQuestWrite) {
    writes[write.questId] = write
  }

  override fun remove(questId: String) {
    writes.remove(questId)
  }
}
