// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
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

    compose.onNodeWithTag(RETRY).performClick()

    assertEquals(1, retries)
  }

  private companion object {
    const val MESSAGE = "Couldn't load your quests."
    const val STATE = "state"
    const val TEXT = "text"
    const val RETRY = "retry"
  }
}
