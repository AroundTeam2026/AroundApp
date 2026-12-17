// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests where [SandboxLocationRepository] says the user is. */
class SandboxLocationRepositoryTest {
  private val default = Location(46.5197, 6.6323)
  private val here = Location(46.2044, 6.1432)

  @Test
  fun theRealPositionIsUsedWhenAllowed() = runTest {
    val sandbox = SandboxLocationRepository(FakeLocationRepository(here), default)

    assertEquals(here, sandbox.currentLocation())
    assertEquals(here, sandbox.currentPreciseLocation())
  }

  @Test
  fun theDefaultIsUsedWithoutARealPosition() = runTest {
    val sandbox = SandboxLocationRepository(FakeLocationRepository(location = null), default)

    assertEquals(default, sandbox.currentPreciseLocation())
    assertEquals(default, sandbox.currentLocation())
  }

  /** The practice venue is placed next to the first position, so moving would be too far away. */
  @Test
  fun thePositionStaysTheFirstOneWhenThePermissionIsGrantedLater() = runTest {
    val real = FakeLocationRepository(location = null)
    val sandbox = SandboxLocationRepository(real, default)
    sandbox.currentLocation()

    real.location = here
    real.preciseLocation = here

    assertEquals(default, sandbox.currentLocation())
    assertEquals(default, sandbox.currentPreciseLocation())
  }
}
