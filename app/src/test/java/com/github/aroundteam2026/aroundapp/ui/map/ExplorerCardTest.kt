// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests what an explorer's card in the nearby list shows, and that tapping it is heard. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// British English shows the time of day in 24 hours
@Config(qualifiers = "en-rGB")
class ExplorerCardTest {
  @get:Rule val compose = createComposeRule()

  private var taps = 0

  private fun show(explorer: NearbyExplorer = LENA, picture: ImageBitmap? = null) {
    compose.setContent {
      AroundAppTheme {
        ExplorerCard(explorer, picture, onClick = { taps++ }, zone = ZoneOffset.UTC)
      }
    }
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  @Test
  fun itShowsTheNameTheWalkingTimeAndWhenTheyAreFreeUntil() {
    show(LENA.copy(distanceMeters = 400.0, availableUntil = FREE_UNTIL_1800_UTC))

    compose.onNodeWithText("Lena M.", useUnmergedTree = true).assertIsDisplayed()
    node(C.Tag.EXPLORER_CARD_WALK_TIME).assert(hasAnyDescendant(hasText("5 min walk")))
    node(C.Tag.EXPLORER_CARD_FREE_UNTIL)
        .assert(hasAnyDescendant(hasText("18:00", substring = true)))
  }

  @Test
  fun withoutTheirDistanceThereIsNoWalkingTime() {
    show(LENA.copy(distanceMeters = null))

    node(C.Tag.EXPLORER_CARD_WALK_TIME).assertDoesNotExist()
    node(C.Tag.EXPLORER_CARD_FREE_UNTIL).assertIsDisplayed()
  }

  @Test
  fun withoutAPictureItShowsTheirInitials() {
    show()

    compose.onNodeWithText("LM", useUnmergedTree = true).assertIsDisplayed()
    node(C.Tag.EXPLORER_CARD_PICTURE).assertDoesNotExist()
  }

  @Test
  fun withAPictureItShowsItInsteadOfTheInitials() {
    show(picture = ImageBitmap(8, 8))

    node(C.Tag.EXPLORER_CARD_PICTURE).assertIsDisplayed()
    compose.onNodeWithText("LM", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun tappingTheCardIsHeardOnce() {
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_CARD).performClick()

    assertEquals(1, taps)
  }

  @Test
  fun theCardIsAsTallAsInFigma() {
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_CARD).assertHeightIsEqualTo(80.dp)
  }

  @Test
  fun withoutAModifierOrAZoneItStillShowsTheCard() {
    compose.setContent { AroundAppTheme { ExplorerCard(LENA, null, onClick = { taps++ }) } }

    compose.onNodeWithTag(C.Tag.EXPLORER_CARD).assertIsDisplayed().performClick()

    assertEquals(1, taps)
    node(C.Tag.EXPLORER_CARD_FREE_UNTIL).assertIsDisplayed()
  }

  private companion object {
    /** 18:00 UTC on 1 December 2026. */
    const val FREE_UNTIL_1800_UTC = 1_796_148_000_000L
    val LENA =
        NearbyExplorer(
            "lena",
            "Lena M.",
            null,
            Location(46.5210, 6.6330),
            distanceMeters = 200.0,
            availableUntil = FREE_UNTIL_1800_UTC,
        )
  }
}
