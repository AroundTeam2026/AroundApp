// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.github.aroundteam2026.aroundapp.model.common.Location
import kotlin.math.pow
import kotlin.math.round

/**
 * Decimals of latitude and longitude kept when an explorer shows themself: 4 is about 10 m, close
 * enough to meet up, while the exact position from the GPS is never stored.
 */
const val PRESENCE_LOCATION_DECIMALS = 4

/**
 * The most hours ahead an explorer can stay visible: the rules refuse an `availableUntil` later
 * than that, as `maxPresenceHours()` in firestore.rules.
 */
const val MAX_PRESENCE_HOURS = 24

/**
 * An explorer whom other explorers can see near them until [availableUntil].
 *
 * @property uid The explorer.
 * @property location Where they are, rounded with [roundedForPresence].
 * @property availableUntil When they stop being visible, in epoch milliseconds.
 * @property updatedAt When they last showed themself, in epoch milliseconds.
 */
data class ExplorerPresence(
    val uid: String,
    val location: Location,
    val availableUntil: Long,
    val updatedAt: Long,
)

/** This location rounded to [PRESENCE_LOCATION_DECIMALS] decimals, as a presence stores it. */
fun Location.roundedForPresence(): Location {
  val scale = 10.0.pow(PRESENCE_LOCATION_DECIMALS)
  return Location(round(lat * scale) / scale, round(lng * scale) / scale)
}
