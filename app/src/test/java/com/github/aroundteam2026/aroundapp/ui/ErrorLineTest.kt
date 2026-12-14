// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests the shared error line. */
@RunWith(RobolectricTestRunner::class)
class ErrorLineTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun theErrorIsAnnouncedWhenItAppears() {
    compose.setContent { AroundAppTheme { ErrorLine("Too long", Modifier.testTag(TAG)) } }

    compose
        .onNodeWithTag(TAG)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  private companion object {
    const val TAG = "errorLine"
  }
}
