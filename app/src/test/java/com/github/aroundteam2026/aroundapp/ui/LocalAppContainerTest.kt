// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.ui.test.junit4.createComposeRule
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests that a screen gets the container it is shown with, and none by default. */
@RunWith(RobolectricTestRunner::class)
class LocalAppContainerTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun aScreenReadsTheContainerItIsShownWith() {
    val container = TestAppContainer()
    var read: AppContainer? = null

    compose.setContent { WithAppContainer(container) { read = LocalAppContainer.current } }

    assertSame(container, read)
  }

  @Test
  fun aScreenShownWithoutOneFailsInsteadOfReachingFirebase() {
    val failure =
        assertThrows(IllegalStateException::class.java) {
          compose.setContent { LocalAppContainer.current }
        }

    assertEquals("No AppContainer provided", failure.message?.substringBefore(":"))
  }
}
