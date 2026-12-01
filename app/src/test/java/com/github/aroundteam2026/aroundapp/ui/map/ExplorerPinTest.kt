// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Tests how an explorer looks on the map: their picture, or else their initials. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExplorerPinTest {
  @get:Rule val compose = createComposeRule()

  private fun show(explorer: NearbyExplorer, picture: ImageBitmap? = null) {
    compose.setContent { AroundAppTheme { ExplorerPin(explorer, picture) } }
  }

  @Test
  fun withoutAPictureItShowsTheInitials() {
    show(LENA)

    compose.onNodeWithTag(C.Tag.EXPLORER_PIN).assertIsDisplayed()
    compose.onNodeWithText("LM").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORER_PIN_PICTURE).assertDoesNotExist()
  }

  @Test
  fun withAPictureItShowsItInsteadOfTheInitials() {
    show(LENA, ImageBitmap(8, 8))

    compose.onNodeWithTag(C.Tag.EXPLORER_PIN_PICTURE).assertIsDisplayed()
    compose.onNodeWithText("LM").assertDoesNotExist()
  }

  @Test
  fun thePinTakesTheModifierItIsGiven() {
    compose.setContent { AroundAppTheme { ExplorerPin(LENA, null, Modifier.testTag("outer")) } }

    compose.onNodeWithTag("outer").assertIsDisplayed()
  }

  @Test
  fun aPictureIsFoundByTheExplorersPictureUrl() {
    val picture = ImageBitmap(8, 8)
    val loaded = mapOf("lena.jpg" to picture)

    assertSame(picture, pictureOf(LENA.copy(pictureUrl = "lena.jpg"), loaded))
    assertNull(pictureOf(LENA.copy(pictureUrl = "tom.jpg"), loaded))
    assertNull(pictureOf(LENA, loaded))
  }

  @Test
  fun aSingleNameGivesOneInitial() {
    show(LENA.copy(name = "Lena"))

    compose.onNodeWithText("L").assertIsDisplayed()
  }

  @Test
  fun anExplorerKeepsTheSameColour() {
    assertEquals(explorerPinColor("lena"), explorerPinColor("lena"))
  }

  @Test
  fun explorersAreToldApartByColour() {
    val colours = listOf("lena", "tom", "ana", "sam", "max", "zoe").map(::explorerPinColor)

    assertNotEquals(1, colours.toSet().size)
  }

  private companion object {
    val LENA =
        NearbyExplorer(
            uid = "lena",
            name = "Lena M.",
            pictureUrl = null,
            location = Location(46.5210, 6.6330),
            distanceMeters = 200.0,
            availableUntil = 1_796_061_600_000L,
        )
  }
}
