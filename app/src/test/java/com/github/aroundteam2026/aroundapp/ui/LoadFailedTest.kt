// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests the shared failed-load state the screens show. */
@RunWith(RobolectricTestRunner::class)
class LoadFailedTest {
  @get:Rule val compose = createComposeRule()

  private val tryAgain =
      ApplicationProvider.getApplicationContext<android.content.Context>()
          .getString(R.string.try_again)

  @Test
  fun itSaysWhatFailedAndTryAgainRetries() {
    var retries = 0
    compose.setContent {
      AroundAppTheme {
        LoadFailed(
            MESSAGE,
            onRetry = { retries++ },
            Modifier.testTag(STATE),
            messageModifier = Modifier.testTag(TEXT),
            retryModifier = Modifier.testTag(RETRY),
        )
      }
    }

    compose.onNodeWithTag(TEXT).assertTextEquals(MESSAGE)
    compose.onNodeWithTag(STATE).assertExists()
    compose.onNodeWithTag(RETRY).assertTextEquals(tryAgain)
    assertEquals(0, retries)

    compose.onNodeWithText(tryAgain).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun aCenteredMessageShowsItsText() {
    compose.setContent { AroundAppTheme { CenteredMessage(MESSAGE, Modifier.testTag(TEXT)) } }

    compose.onNodeWithTag(TEXT).assertTextEquals(MESSAGE)
  }

  // Centred in the whole space, between the screen's side margins
  @Test
  fun centeredInScreenCentresItsContent() {
    compose.setContent {
      AroundAppTheme { CenteredInScreen { Box(Modifier.size(CONTENT_SIZE).testTag(CONTENT)) } }
    }

    val root = compose.onRoot().getBoundsInRoot()
    val content = compose.onNodeWithTag(CONTENT).getBoundsInRoot()
    assertEquals(root.left + root.right, content.left + content.right)
    assertEquals(root.top + root.bottom, content.top + content.bottom)
  }

  @Test
  fun centeredInScreenKeepsTheScreensSideMargins() {
    compose.setContent {
      AroundAppTheme {
        CenteredInScreen {
          Box(Modifier.size(width = 10_000.dp, height = CONTENT_SIZE).testTag(CONTENT))
        }
      }
    }

    val root = compose.onRoot().getBoundsInRoot()
    val content = compose.onNodeWithTag(CONTENT).getBoundsInRoot()
    assertEquals(root.left + AroundSpacing.ScreenHorizontal, content.left)
    assertEquals(root.right - AroundSpacing.ScreenHorizontal, content.right)
  }

  private companion object {
    const val MESSAGE = "Couldn't load your quests."
    const val STATE = "state"
    const val TEXT = "text"
    const val RETRY = "retry"
    const val CONTENT = "content"
    val CONTENT_SIZE = 40.dp
  }
}
