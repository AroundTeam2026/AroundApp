// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import kotlinx.coroutines.flow.Flow

/**
 * Which explorers other explorers can see near them, and until when. Being visible is opt-in, and
 * each explorer has at most one presence.
 */
interface PresenceRepository {
  /**
   * Shows [uid] to other explorers at [location] until [availableUntil], replacing any earlier
   * presence of theirs. The location is stored rounded with [roundedForPresence].
   */
  suspend fun show(uid: String, location: Location, availableUntil: Long): Result<Unit>

  /** Hides [uid]: deletes their document. Hiding an explorer who isn't shown succeeds. */
  suspend fun hide(uid: String): Result<Unit>

  /**
   * The explorer's own document, or null while they are hidden. A presence whose `availableUntil`
   * has passed can still be emitted until it is deleted, so callers compare it with the time.
   */
  fun observeOwn(uid: String): Flow<ExplorerPresence?>

  /** Explorers in [bounds] still available at [now], the caller included if they are shown. */
  fun observeNearby(bounds: GeoBounds, now: Long): Flow<List<ExplorerPresence>>
}
