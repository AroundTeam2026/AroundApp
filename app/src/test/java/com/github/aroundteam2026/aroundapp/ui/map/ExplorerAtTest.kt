// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.graphics.Point
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.google.android.gms.maps.Projection
import com.google.android.gms.maps.model.LatLng
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Tests which explorer a tap on the map picks. */
@RunWith(AndroidJUnit4::class)
class ExplorerAtTest {
  /** At density 1, a pin is 52 px wide and 62 px high, standing on its tip. */
  private val density = Density(1f)

  private fun explorer(uid: String) =
      NearbyExplorer(uid, uid, null, Location(46.5, 6.6), 100.0, 1_796_061_600_000L)

  private val lena = explorer("lena")
  private val tom = explorer("tom")

  /** Puts every explorer's tip at (200, 300), unless [tips] says where. */
  private fun at(
      tap: Offset?,
      explorers: List<NearbyExplorer> = listOf(lena),
      tips: Map<String, Point> = emptyMap(),
  ) = explorerAt(tap, explorers, density) { tips[it.uid] ?: Point(200, 300) }

  @Test
  fun theMapsProjectionSaysWhereEachExplorerStands() {
    val map = mockk<Projection>()
    every { map.toScreenLocation(LatLng(46.5, 6.6)) } returns Point(200, 300)

    assertEquals(lena, explorerAt(Offset(200f, 270f), listOf(lena), density, map))
    assertNull(explorerAt(Offset(200f, 100f), listOf(lena), density, map))
  }

  @Test
  fun aTapOnThePinPicksTheExplorer() {
    assertEquals(lena, at(Offset(200f, 270f)))
  }

  @Test
  fun theEdgesOfThePinCount() {
    assertEquals(lena, at(Offset(174f, 238f)))
    assertEquals(lena, at(Offset(226f, 300f)))
  }

  @Test
  fun aTapBesideAboveOrBelowThePinPicksNobody() {
    assertNull(at(Offset(173f, 270f)))
    assertNull(at(Offset(227f, 270f)))
    assertNull(at(Offset(200f, 237f)))
    assertNull(at(Offset(200f, 301f)))
  }

  @Test
  fun aTapWithoutAPositionPicksNobody() {
    assertNull(at(null))
  }

  @Test
  fun whileTheMapCannotProjectNobodyIsPicked() {
    assertNull(explorerAt(Offset(200f, 270f), listOf(lena), density, null as Projection?))
  }

  @Test
  fun withNoExplorerNobodyIsPicked() {
    assertNull(at(Offset(200f, 270f), explorers = emptyList()))
  }

  @Test
  fun eachExplorerIsMatchedAtTheirOwnTip() {
    val tips = mapOf("lena" to Point(100, 300), "tom" to Point(400, 300))

    assertEquals(tom, at(Offset(400f, 270f), listOf(lena, tom), tips))
    assertEquals(lena, at(Offset(100f, 270f), listOf(lena, tom), tips))
  }

  @Test
  fun wherePinsOverlapTheNearerExplorerWins() {
    assertEquals(lena, at(Offset(200f, 270f), listOf(lena, tom)))
  }

  @Test
  fun thePinGrowsWithTheScreensDensity() {
    val picked =
        explorerAt(Offset(200f, 300f - 100f), listOf(lena), Density(2f)) { Point(200, 300) }

    assertEquals(lena, picked)
  }
}
