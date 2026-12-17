// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.rule.GrantPermissionRule
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Plays every flow in [TutorialCatalog] on its role's real screens, by its steps' `perform`
 * actions, so a flow whose target left its screen, or whose step can't be finished any more, fails
 * here. On a device, as the explorer's flow uses the real map.
 */
@RunWith(Parameterized::class)
class TutorialFlowsDeviceTest(id: String) {
  @get:Rule(order = 0)
  val permissions: GrantPermissionRule = GrantPermissionRule.grant(*TUTORIAL_PERMISSIONS)
  @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

  private val flow = TutorialCatalog.App.all.single { it.id == id }

  // No position: the world is built around the map's default, where the map also looks
  private val real = TestAppContainer(locations = FakeLocationRepository(location = null))

  @Test
  fun playsToTheEnd() {
    compose.playTutorial(flow, real, USER)

    compose.runOnIdle {
      assertEquals(mapOf((USER to flow.id) to flow.version), real.onboarding.done)
    }
  }

  companion object {
    private const val USER = "ada"

    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun flows() = TutorialCatalog.App.all.map { it.id }
  }
}
