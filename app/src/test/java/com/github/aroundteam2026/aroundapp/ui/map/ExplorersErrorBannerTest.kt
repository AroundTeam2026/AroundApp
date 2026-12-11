// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the banner Explorers mode shows when the explorers failed to load. */
@RunWith(AndroidJUnit4::class)
class ExplorersErrorBannerTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun itSaysTheExplorersFailedAndTryAgainCallsBack() {
    var tries = 0
    // Placed by its caller, as a modifier lets any screen do
    compose.setContent {
      AroundAppTheme { ExplorersErrorBanner({ tries++ }, Modifier.fillMaxWidth()) }
    }

    compose.onNodeWithTag(C.Tag.EXPLORERS_ERROR_BANNER).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.map_explorers_failed)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.map_explorers_failed_detail)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.EXPLORERS_TRY_AGAIN).performClick()

    assertEquals(1, tries)
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
