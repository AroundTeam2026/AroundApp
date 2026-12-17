// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme

/** What the flows need granted, so no system dialog covers the screens: the map asks for both. */
val TUTORIAL_PERMISSIONS =
    listOfNotNull(
            ACCESS_FINE_LOCATION,
            ACCESS_COARSE_LOCATION,
            POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU },
        )
        .toTypedArray()

/**
 * How long one step may take on a device: the other side acts after 1.5 s, the world waits up to 5
 * s for the phone's position, and a CI emulator draws the map slowly.
 */
private const val STEP_TIMEOUT_MS = 20_000L

/** What the host shows when no tutorial is played. */
private const val REAL_APP = "The real app"

/**
 * Starts [flow] for [uid] in [TutorialHost], over the real app's [real] container, and plays it to
 * the end as a user following the banner would: for each step, its target is on screen, then its
 * `perform` actions are done, then the step is done, by them or by the other side after its delay.
 * Then it taps "Finish" and waits for the real app to come back.
 *
 * @throws AssertionError On the first target that never shows up or step that is never done.
 */
fun ComposeContentTestRule.playTutorial(flow: Tutorial, real: AppContainer, uid: String) {
  val context = InstrumentationRegistry.getInstrumentation().targetContext
  lateinit var tutorials: TutorialSessionViewModel
  setContent {
    WithAppContainer(real) {
      AroundAppTheme {
        tutorials = viewModel(factory = TutorialSessionViewModel.factory(real, uid, context))
        TutorialHost(tutorials, onEnd = {}) { Text(REAL_APP) }
      }
    }
  }
  runOnIdle { tutorials.start(flow) }
  await({ "${flow.id} never started" }) { tutorials.state.value is TutorialSessionState.Playing }
  val session = (tutorials.state.value as TutorialSessionState.Playing).session

  val ui = session.runner.uiState
  while (!ui.value.isComplete) {
    val index = ui.value.stepIndex
    val step = flow.steps[index]
    val name = "Step ${index + 1} of ${flow.id}"
    // In the overlay's registry, so the banner can highlight it, not just somewhere on screen
    step.target?.let { target ->
      await({ "$name: $target isn't on screen; on screen: ${session.visibleTargets.value}" }) {
        target in session.visibleTargets.value
      }
    }
    step.perform.forEach { action ->
      when (action) {
        is TutorialAction.Tap -> node(action.target, name).shown().performClick()
        is TutorialAction.Type -> node(action.target, name).shown().performTextInput(action.text)
      }
      waitForIdle()
    }
    await({ "$name isn't done; on screen: ${session.visibleTargets.value}" }) {
      ui.value.isComplete || ui.value.stepIndex > index
    }
  }

  onNodeWithTag(C.Tag.TUTORIAL_FINISH).performClick()
  await({ "The real app isn't back after ${flow.id}" }) {
    onAllNodesWithText(REAL_APP).fetchSemanticsNodes().isNotEmpty()
  }
}

/** Waits for [condition], failing with [message] if it doesn't hold in time. */
private fun ComposeContentTestRule.await(message: () -> String, condition: () -> Boolean) {
  try {
    waitUntil(timeoutMillis = STEP_TIMEOUT_MS, condition = condition)
  } catch (e: ComposeTimeoutException) {
    throw AssertionError(message(), e)
  }
}

/**
 * The node [target] marks, once it is there; a list row's tag is the target's followed by the row's
 * id.
 */
private fun ComposeContentTestRule.node(
    target: TutorialTarget,
    step: String,
): SemanticsNodeInteraction {
  val marked =
      SemanticsMatcher("is ${target.name}") {
        val tag = it.config.getOrNull(SemanticsProperties.TestTag)
        tag == target.tag || tag?.startsWith("${target.tag}_") == true
      }
  await({ "$step: nothing is marked $target" }) {
    onAllNodes(marked).fetchSemanticsNodes().isNotEmpty()
  }
  return onAllNodes(marked).onFirst()
}

/** Scrolls to this node if it is off screen, as a user would before tapping it. */
private fun SemanticsNodeInteraction.shown() = apply { if (!isDisplayed()) performScrollTo() }
