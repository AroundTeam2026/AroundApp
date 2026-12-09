// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests the screen shown when what a signed-in user needs couldn't be read. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w413dp-h917dp-mdpi")
class RetryOrSignOutTest {
  @get:Rule val compose = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private var retries = 0
  private var signOuts = 0

  private fun show() = compose.setContent {
    AroundAppTheme {
      RetryOrSignOut(
          message = MESSAGE,
          onRetry = { retries++ },
          onSignOut = { signOuts++ },
          modifier = Modifier.testTag(SCREEN),
      )
    }
  }

  @Test
  fun showsTheMessageOnTheTaggedScreen() {
    show()

    compose.onNodeWithTag(SCREEN).assertIsDisplayed()
    compose.onNodeWithText(MESSAGE).assertIsDisplayed()
  }

  @Test
  fun theRetryButtonOnlyRetries() {
    show()

    compose
        .onNodeWithTag(C.Tag.RETRY_OR_SIGN_OUT_RETRY)
        .assertTextEquals(context.getString(R.string.retry_or_sign_out_retry))
        .performClick()

    assertEquals(1, retries)
    assertEquals(0, signOuts)
  }

  @Test
  fun theSignOutButtonOnlySignsOut() {
    show()

    compose
        .onNodeWithTag(C.Tag.RETRY_OR_SIGN_OUT_SIGN_OUT)
        .assertTextEquals(context.getString(R.string.auth_sign_out))
        .performClick()

    assertEquals(0, retries)
    assertEquals(1, signOuts)
  }

  // Without the screen's background, the message fell back to black, unreadable in dark mode
  @Test
  fun theMessageUsesTheThemesTextColourInBothModes() {
    var dark by mutableStateOf(false)
    var expected = Color.Unspecified
    compose.setContent {
      AroundAppTheme(darkTheme = dark) {
        expected = MaterialTheme.colorScheme.onBackground
        RetryOrSignOut(MESSAGE, onRetry = {}, onSignOut = {})
      }
    }

    for (mode in listOf(false, true)) {
      dark = mode
      compose.waitForIdle()

      assertEquals("dark=$mode", expected, messageColour())
    }
  }

  /** The colour the message is drawn in. */
  private fun messageColour(): Color {
    val layouts = mutableListOf<TextLayoutResult>()
    compose
        .onNodeWithTag(C.Tag.RETRY_OR_SIGN_OUT_MESSAGE)
        .fetchSemanticsNode()
        .config[SemanticsActions.GetTextLayoutResult]
        .action
        ?.invoke(layouts)
    return layouts.single().layoutInput.style.color
  }

  private companion object {
    const val MESSAGE = "Couldn't load this"
    const val SCREEN = "screen"
  }
}
