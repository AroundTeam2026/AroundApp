// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

/**
 * The reservations this device created, to tell which ones the server then refused, also after the
 * app was killed and opened again: what it learns goes to [store].
 *
 * Firestore lists a write as pending at once and keeps an unsent one across restarts; a refused one
 * then vanishes, while one answered or cancelled stays listed. A refusal, and whether the explorer
 * was told, is remembered until the quest is booked again or another reservation of it stands. Not
 * thread-safe: use it from the main thread.
 */
class RefusedWrites(private val store: RefusedWritesStore) {
  /** The writes not settled yet, by reservation id. */
  private val written = mutableMapOf<String, RecordedWrite>()

  /** The writes the server refused, by reservation id. */
  private val refused = mutableMapOf<String, RecordedWrite>()

  /**
   * The writes a screen listed as pending before this run, by reservation id. No list a screen
   * hears in this run is older than that, so any screen may refuse them.
   */
  private val listedBefore = mutableSetOf<String>()

  init {
    load()
  }

  /** The quests whose reservation the server refused, until they are booked again. */
  val refusedQuests: Set<String>
    get() = refused.values.mapTo(mutableSetOf()) { it.questId }

  /** Whether the server refused a reservation that [markReported] hasn't covered yet. */
  val hasUnreportedRefusal: Boolean
    get() = refused.values.any { it.state == WriteState.REFUSED }

  /**
   * Records that the explorer was told about the refusals so far, so they aren't told again after a
   * restart. The quests keep showing "try again" in [refusedQuests].
   */
  fun markReported() {
    refused.values
        .filter { it.state == WriteState.REFUSED }
        .forEach { save(it.copy(state = WriteState.REPORTED)) }
  }

  /**
   * Remembers that this device created the reservation [reservationId] for the quest [questId],
   * which ends an earlier refusal of that quest.
   */
  fun record(reservationId: String, questId: String) {
    refused.values.filter { it.questId == questId }.forEach { forget(it.reservationId) }
    save(RecordedWrite(reservationId, questId, WriteState.WRITTEN))
  }

  /**
   * What one screen hears of the explorer's reservations. Screens share a [RefusedWrites] but each
   * listens on its own and may hold an older list, so a write of this run is refused only when the
   * screen judging it saw it pending and then gone. One listed before the run is refused by any
   * screen, since its first list may come after the refusal.
   */
  inner class Hearing internal constructor() {
    private val pending = mutableSetOf<String>()

    /**
     * The quests whose recorded reservation the server newly refused, given the explorer's latest
     * [reservations]: listed as pending, then gone, e.g. as the quest was deactivated meanwhile.
     * One not listed yet, answered or cancelled isn't refused. Each refusal is reported once and
     * stays in [refusedQuests].
     */
    fun refusedIn(reservations: List<Reservation>): Set<String> {
      reservations.filter { it.status == ReservationStatus.PENDING }.mapTo(pending) { it.id }
      return judge(reservations, pending + listedBefore)
    }
  }

  /** A screen's own view of the reservations, to judge refusals by. */
  fun hearing() = Hearing()

  private fun judge(reservations: List<Reservation>, heard: Set<String>): Set<String> {
    val byId = reservations.associateBy { it.id }
    val standing = reservations.filter { it.status.isActive }.map { it.questId }.toSet()
    refused.values.filter { it.questId in standing }.forEach { forget(it.reservationId) }
    val newlyRefused = mutableSetOf<String>()
    for (write in written.values.toList()) {
      val current = byId[write.reservationId]
      when {
        current == null && write.state == WriteState.SHOWN && write.reservationId in heard -> {
          newlyRefused += write.questId
          save(write.copy(state = WriteState.REFUSED))
        }
        current == null -> Unit // Not listed yet, or by a screen with an older list
        current.status == ReservationStatus.PENDING -> {
          if (write.state != WriteState.SHOWN) save(write.copy(state = WriteState.SHOWN))
        }
        else -> forget(write.reservationId)
      }
    }
    return newlyRefused
  }

  private fun load() {
    written.clear()
    refused.clear()
    val remembered = store.all()
    remembered.forEach(::track)
    remembered.filter { it.state == WriteState.SHOWN }.mapTo(listedBefore) { it.reservationId }
  }

  private fun save(write: RecordedWrite) {
    track(write)
    store.put(write)
  }

  /** Files [write] under what is unsettled or refused, whichever its state says. */
  private fun track(write: RecordedWrite) {
    val refusedNow = write.state == WriteState.REFUSED || write.state == WriteState.REPORTED
    (if (refusedNow) refused else written)[write.reservationId] = write
    (if (refusedNow) written else refused).remove(write.reservationId)
  }

  private fun forget(reservationId: String) {
    written.remove(reservationId)
    refused.remove(reservationId)
    store.remove(reservationId)
  }
}
