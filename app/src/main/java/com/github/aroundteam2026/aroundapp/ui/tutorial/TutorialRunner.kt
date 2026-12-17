// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/** How a tutorial ended. */
enum class TutorialEnd {
  /** The user left it before the end ("Leave"). */
  LEFT,
  /** The user finished it ("Finish", once every step is done). */
  FINISHED,
}

/**
 * Where the user is in a tutorial, for the banner.
 *
 * @property stepIndex The index of the step the user is on, or the step count once all are done.
 * @property stepCount How many steps the tutorial has.
 * @property step The step the user is on, or null once all are done.
 * @property ended How it ended, or null while it runs.
 */
data class TutorialUiState(
    val stepIndex: Int,
    val stepCount: Int,
    val step: TutorialStep?,
    val ended: TutorialEnd? = null,
) {
  /** Whether every step is done, so the banner offers "Finish". */
  val isComplete: Boolean
    get() = step == null
}

/**
 * Moves the user through [tutorial]'s steps, in order and only forward, and plays its actors on
 * [world] with delays on this ViewModel's clock, until the tutorial ends.
 *
 * Each time [world] or [visibleTargets] change, every step from the current one whose condition
 * holds is done, so a step the user already did when they reach it is done at once. A done step
 * stays done, even if its condition stops holding.
 *
 * @param world The tutorial's sandbox, which the host also gives the screens.
 * @param visibleTargets The targets on screen, as the overlay's registry reports them.
 */
class TutorialRunner(
    tutorial: Tutorial,
    private val world: SandboxWorld,
    visibleTargets: StateFlow<Set<TutorialTarget>>,
) : ViewModel() {
  private val steps = tutorial.steps

  private val _uiState = MutableStateFlow(TutorialUiState(0, steps.size, steps.first()))
  val uiState: StateFlow<TutorialUiState> = _uiState.asStateFlow()

  /** The actors and the steps' conditions, cancelled when the tutorial ends. */
  private val session = viewModelScope.launch {
    tutorial.actors.forEach { actor -> launch { actor.play(world) } }
    combine(world.state, visibleTargets) { snapshot, visible -> TutorialState(snapshot, visible) }
        .onEach { advance(it) }
        .launchIn(this)
  }

  /** Ends the tutorial at any step ("Leave"): the actors stop and no step moves any more. */
  fun leave() = end(TutorialEnd.LEFT) { true }

  /** Ends the tutorial once every step is done ("Finish"); before that, does nothing. */
  fun finish() = end(TutorialEnd.FINISHED) { it.isComplete }

  private fun advance(state: TutorialState) = _uiState.update { ui ->
    var index = ui.stepIndex
    while (index < steps.size && steps[index].isDone(state)) index++
    ui.copy(stepIndex = index, step = steps.getOrNull(index))
  }

  private fun end(how: TutorialEnd, allowed: (TutorialUiState) -> Boolean) {
    val ended = _uiState.updateAndGet {
      if (it.ended == null && allowed(it)) it.copy(ended = how) else it
    }
    if (ended.ended != null) session.cancel()
  }

  companion object {
    /**
     * Builds the runner of [tutorial] on its [world]. Unlike the screens' factories it takes no
     * `AppContainer`: it reads no repository, only the sandbox the host builds the container from.
     */
    fun factory(
        tutorial: Tutorial,
        world: SandboxWorld,
        visibleTargets: StateFlow<Set<TutorialTarget>>,
    ): ViewModelProvider.Factory = viewModelFactory {
      initializer { TutorialRunner(tutorial, world, visibleTargets) }
    }
  }
}
