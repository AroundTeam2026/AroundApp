// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
// Real text measurement, so a long label really wraps
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AroundButtonTest {
  @get:Rule val compose = createComposeRule()
  private var clicks = 0

  /** The button labelled [label], in a column [width] wide. */
  private fun show(label: String, width: Dp = 360.dp, enabled: Boolean = true) {
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.width(width)) {
          AroundButton(
              label,
              onClick = { clicks++ },
              modifier = Modifier.testTag(BUTTON),
              enabled = enabled,
          )
        }
      }
    }
  }

  @Test
  fun aOneLineLabelHasTheFigmaHeight_andTappingItCallsOnClick() {
    show("Get started")

    compose.onNodeWithTag(BUTTON).assertHeightIsEqualTo(AroundButtonHeight).performClick()

    assertEquals(1, clicks)
  }

  @Test
  fun aLabelOnSeveralLinesMakesItTaller_andIsCentred() {
    val label = "Turn on notifications for the quests around you"
    show(label, width = 120.dp)

    compose.assertButtonFitsAndCentresItsLabel(BUTTON, label)
  }

  @Test
  fun aDisabledButtonIgnoresTaps() {
    show("Saving…", enabled = false)

    compose.onNodeWithTag(BUTTON).assertIsNotEnabled().performClick()

    assertEquals(0, clicks)
  }

  @Test
  fun aCompactButtonTakesItsOwnHeightRatherThanTheTouchTarget() {
    compose.setContent {
      AroundAppTheme {
        // The space the button takes in its parent, where Material would add its 48 dp touch target
        Box(Modifier.testTag(SLOT)) {
          CompactButton {
            Button(onClick = {}, Modifier.heightIn(min = COMPACT_HEIGHT)) {
              AroundButtonLabel("Turn on")
            }
          }
        }
      }
    }

    compose.onNodeWithTag(SLOT).assertHeightIsEqualTo(COMPACT_HEIGHT)
  }

  @Test
  fun aCompactButtonStillTakesTapsWithinTheTouchTarget() {
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.padding(COMPACT_HEIGHT)) {
          CompactButton {
            Button(
                onClick = { clicks++ },
                Modifier.heightIn(min = COMPACT_HEIGHT).testTag(BUTTON),
            ) {
              AroundButtonLabel("Turn on")
            }
          }
        }
      }
    }

    // Just above it: Compose still widens a small button's touch area to 48 dp
    compose.onNodeWithTag(BUTTON).performTouchInput { click(Offset(centerX, -1.dp.toPx())) }

    assertEquals(1, clicks)
  }

  private companion object {
    const val BUTTON = "button"
    const val SLOT = "slot"
    val COMPACT_HEIGHT = 44.dp
  }
}
