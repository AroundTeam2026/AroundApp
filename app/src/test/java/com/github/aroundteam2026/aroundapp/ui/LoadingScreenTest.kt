// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import android.content.Context
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Venue entry, profile setup and the tutorial show [LoadingScreen]'s default spinner; only the
 * app's own loading replaces it, with the wordmark.
 */
@RunWith(AndroidJUnit4::class)
class LoadingScreenTest {
  @get:Rule val compose = createComposeRule()

  private fun spinner() =
      compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))

  private fun wordmark() =
      compose.onNodeWithContentDescription(
          ApplicationProvider.getApplicationContext<Context>().getString(R.string.app_name)
      )

  @Test
  fun withoutContentItShowsASpinner() {
    compose.setContent { LoadingScreen() }

    spinner().assertIsDisplayed()
  }

  @Test
  fun contentReplacesTheSpinner() {
    compose.setContent { LoadingScreen { AroundWordmark() } }

    wordmark().assertIsDisplayed()
    spinner().assertDoesNotExist()
  }
}
