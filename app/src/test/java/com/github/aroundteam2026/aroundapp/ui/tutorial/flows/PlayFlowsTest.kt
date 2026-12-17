// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial.flows

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.tutorial.Tutorial
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialAction
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialHost
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialSessionState
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialSessionViewModel
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Plays each flow on its role's real screens, through [TutorialHost], doing only what its steps'
 * `perform` says, as a user following the banner would.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class PlayFlowsTest {
  @get:Rule val compose = createEmptyComposeRule()
  private val scenario = ActivityScenario.launch(ComponentActivity::class.java)

  @After fun tearDown() = scenario.close()

  // No position: the world is built around the map's default, where the map also looks
  private val real = TestAppContainer(locations = FakeLocationRepository(location = null))
  private lateinit var tutorials: TutorialSessionViewModel

  @Test fun anExplorerFinishesTheirFirstQuest() = play(ExplorerFirstQuest)

  @Test fun aVenueFinishesItsFirstQuest() = play(VenueFirstQuest)

  /**
   * Plays [flow] step by step: each step's target is on screen before its actions, and the step is
   * done once they, and the other side after its delay, are. A step the other side finishes during
   * that delay is passed, as the user would see it.
   */
  private fun play(flow: Tutorial) {
    scenario.onActivity { activity ->
      shadowOf(activity.application).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
      activity.setContent {
        WithAppContainer(real) {
          AroundAppTheme {
            tutorials = viewModel(factory = TutorialSessionViewModel.factory(real, USER, activity))
            TutorialHost(tutorials, onEnd = {}) { Text(REAL_APP) }
          }
        }
      }
    }
    compose.waitForIdle()
    compose.runOnIdle { tutorials.start(flow) }
    compose.waitForIdle()
    val session = (tutorials.state.value as TutorialSessionState.Playing).session

    val ui = session.runner.uiState
    while (!ui.value.isComplete) {
      val index = ui.value.stepIndex
      val step = flow.steps[index]
      step.target?.let { node(it).assertIsDisplayed() }
      step.perform.forEach { action ->
        when (action) {
          is TutorialAction.Tap -> node(action.target).shown().performClick()
          is TutorialAction.Type -> node(action.target).shown().performTextInput(action.text)
        }
        compose.waitForIdle()
      }
      // The other side acts after its delay
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
      compose.waitForIdle()
      assertTrue(
          "Step ${index + 1} isn't done; on screen: ${session.visibleTargets.value}",
          ui.value.isComplete || ui.value.stepIndex > index,
      )
    }

    compose.onNodeWithTag(C.Tag.TUTORIAL_FINISH).performClick()
    compose.waitForIdle()
    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    assertEquals(mapOf((USER to flow.id) to flow.version), real.onboarding.done)
  }

  /** The node [target] marks; a list row's tag is the target's followed by the row's id. */
  private fun node(target: TutorialTarget) =
      compose
          .onAllNodes(
              SemanticsMatcher("is ${target.name}") {
                val tag = it.config.getOrNull(SemanticsProperties.TestTag)
                tag == target.tag || tag?.startsWith("${target.tag}_") == true
              }
          )
          .onFirst()

  /** Scrolls to this node if it is off screen, as a user would before tapping it. */
  private fun SemanticsNodeInteraction.shown() = apply { if (!isDisplayed()) performScrollTo() }

  private companion object {
    const val USER = "ada"
    const val REAL_APP = "The real app"
  }
}
