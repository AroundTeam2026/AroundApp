// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

/**
 * How long an explorer chooses to be seen by other explorers, besides a custom end time.
 *
 * @property minutes How long it lasts, or null for [ALL_DAY], which ends at midnight.
 */
enum class VisibilityPreset(val minutes: Int?) {
  THIRTY_MINUTES(30),
  ONE_HOUR(60),
  THREE_HOURS(3 * 60),
  /** Until midnight, only offered before [VisibilityViewModel.ALL_DAY_LAST_HOUR]:00. */
  ALL_DAY(null),
}

/** What went wrong last. Each one has a retry. */
enum class VisibilityError {
  /** The explorer's own visibility couldn't be read. */
  LOAD_FAILED,
  /**
   * The phone couldn't tell precisely where it is: no precise location permission, or no fix in
   * time. Nothing was shared.
   */
  NO_LOCATION,
  /** Showing the explorer, or adding time, failed. */
  SHOW_FAILED,
  /** Hiding the explorer failed. */
  HIDE_FAILED,
}

/**
 * The state of the "Meet explorers" card.
 *
 * @property loading Until the explorer's own visibility is first read.
 * @property visibleUntil While others can see the explorer, when that ends (epoch ms); null while
 *   hidden.
 * @property presets What the explorer can pick, in order. [VisibilityPreset.ALL_DAY] is left out
 *   from [VisibilityViewModel.ALL_DAY_LAST_HOUR]:00.
 * @property canExtend Whether "+30 min" is offered: only while visible, and only when the new end
 *   stays within [com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS] from now.
 * @property offline Showing, adding time and hiding need a connection, so they are unavailable.
 * @property busy A change is being sent, so the buttons ignore taps.
 * @property error The last failure, until the next attempt.
 */
data class VisibilityUiState(
    val loading: Boolean = true,
    val visibleUntil: Long? = null,
    val presets: List<VisibilityPreset> = emptyList(),
    val canExtend: Boolean = false,
    val offline: Boolean = false,
    val busy: Boolean = false,
    val error: VisibilityError? = null,
)
