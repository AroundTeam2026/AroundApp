// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.github.aroundteam2026.aroundapp.model.common.Location
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests [roundedForPresence]. */
class ExplorerPresenceTest {
  @Test
  fun roundedForPresence_keepsFourDecimals() {
    assertEquals(Location(46.52, 6.6336), Location(46.519962, 6.633597).roundedForPresence())
  }

  @Test
  fun roundedForPresence_roundsNegativeCoordinatesToTheNearestToo() {
    assertEquals(
        Location(-33.8688, 151.2093),
        Location(-33.868821, 151.209288).roundedForPresence(),
    )
  }
}
