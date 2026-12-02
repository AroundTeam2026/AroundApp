// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import com.github.aroundteam2026.aroundapp.model.common.Location

/** The nearby explorers the Explorers mode's tests share, each free until two hours after [NOW]. */
internal object TestExplorers {
  const val NOW = 1_796_054_400_000L
  const val MINUTE_MILLIS = 60_000L

  val LENA =
      NearbyExplorer(
          "lena",
          "Lena M.",
          null,
          Location(46.5210, 6.6330),
          distanceMeters = 200.0,
          availableUntil = NOW + 120 * MINUTE_MILLIS,
      )
  val TOM = LENA.copy(uid = "tom", name = "Tom K.", distanceMeters = 400.0)
  val AICHA = LENA.copy(uid = "aicha", name = "Aïcha J.", distanceMeters = 650.0)
}
