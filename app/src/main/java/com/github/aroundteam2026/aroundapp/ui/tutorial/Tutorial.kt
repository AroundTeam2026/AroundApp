// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.annotation.StringRes
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.ui.tutorial.flows.ExplorerFirstQuest
import com.github.aroundteam2026.aroundapp.ui.tutorial.flows.VenueFirstQuest

// How a tutorial is written: flows are Kotlin data, checked by the compiler (docs/tutorials.md,
// decision 4). A flow file calls tutorial(...) and is listed in TutorialCatalog.

/**
 * What a step's condition reads: what happened, never a tap, so the screens don't know about
 * tutorials (docs/tutorials.md, decision 3).
 *
 * @property world What the tutorial's world holds now.
 * @property visible The targets on screen now.
 */
data class TutorialState(val world: SandboxSnapshot, val visible: Set<TutorialTarget>)

/**
 * Something a user does to finish a step: what the flow tests play, and how a reader follows it.
 */
sealed interface TutorialAction {
  /** Taps [target]. */
  data class Tap(val target: TutorialTarget) : TutorialAction

  /** Types [text] into [target]. */
  data class Type(val target: TutorialTarget, val text: String) : TutorialAction
}

/** The user taps [target]. */
fun tap(target: TutorialTarget): TutorialAction = TutorialAction.Tap(target)

/** The user types [text] into [target]. */
fun type(target: TutorialTarget, text: String): TutorialAction = TutorialAction.Type(target, text)

/**
 * One thing the user does in a tutorial.
 *
 * @property instruction What the banner tells the user to do.
 * @property target What the overlay highlights, or null for nothing.
 * @property perform What a user does to finish it, in order; empty when the other side does it.
 * @property isDone Whether it is done in a state. Once it holds, the step stays done. It is read
 *   only once the user reaches the step, so a step the user can skip must also hold after it, as
 *   "open the quest" once the user accepts from the quest's card instead:
 *   ```
 *   ACCEPT_QUEST in visible || world.reservations.isNotEmpty()
 *   ```
 */
class TutorialStep(
    @StringRes val instruction: Int,
    val target: TutorialTarget?,
    val perform: List<TutorialAction>,
    val isDone: TutorialState.() -> Boolean,
)

/** Builds the world a tutorial starts with. */
fun interface TutorialScenario {
  /**
   * The world around [origin], the user's position or the map's default, naming what it holds with
   * [string], which reads a string resource. [player] is the signed-in user's uid, which is also
   * the id of their venue, as the app creates it.
   */
  fun build(origin: Location, player: String, string: (Int) -> String): SandboxSnapshot
}

/**
 * A practice flow, as data: one per file in `ui/tutorial/flows/`, built with [tutorial] and listed
 * in [TutorialCatalog].
 *
 * @property id Its name in the progress store, which never changes.
 * @property version Goes up when what it asks of the user changes.
 * @property role Who plays it.
 * @property title Its name.
 * @property scenario The world it starts with.
 * @property actors Who plays the other side, from the start to the end.
 * @property steps What the user does, in order; at least one.
 */
class Tutorial(
    val id: String,
    val version: Int,
    val role: Role,
    @StringRes val title: Int,
    val scenario: TutorialScenario,
    val actors: List<TutorialActor>,
    val steps: List<TutorialStep>,
)

/** Keeps a flow's builders apart, so a step can't be added inside `actors { }`. */
@DslMarker annotation class TutorialDsl

/**
 * The flow [id], at [version], for [role], as [build] describes it.
 *
 * @throws IllegalArgumentException If [build] gives it no title or no step.
 */
fun tutorial(id: String, version: Int, role: Role, build: TutorialBuilder.() -> Unit): Tutorial =
    TutorialBuilder().apply(build).build(id, version, role)

/** What a flow file writes inside [tutorial]. */
@TutorialDsl
class TutorialBuilder internal constructor() {
  @StringRes private var title: Int? = null
  private var scenario = TutorialScenario { _, _, _ -> SandboxSnapshot() }
  private val actors = mutableListOf<TutorialActor>()
  private val steps = mutableListOf<TutorialStep>()

  /** Names the flow. */
  fun title(@StringRes title: Int) {
    this.title = title
  }

  /** The world it starts with; an empty one if not given. */
  fun scenario(scenario: TutorialScenario) {
    this.scenario = scenario
  }

  /** Who plays the other side. */
  fun actors(add: ActorsBuilder.() -> Unit) {
    actors += ActorsBuilder().apply(add).actors
  }

  /** The next step, finished by the single action [perform]; see [TutorialStep]. */
  fun step(
      @StringRes instruction: Int,
      target: TutorialTarget? = null,
      perform: TutorialAction,
      isDone: TutorialState.() -> Boolean,
  ) = step(instruction, target, listOf(perform), isDone)

  /** The next step; see [TutorialStep]. */
  fun step(
      @StringRes instruction: Int,
      target: TutorialTarget? = null,
      perform: List<TutorialAction> = emptyList(),
      isDone: TutorialState.() -> Boolean,
  ) {
    steps += TutorialStep(instruction, target, perform, isDone)
  }

  internal fun build(id: String, version: Int, role: Role): Tutorial {
    val title = requireNotNull(title) { "The tutorial $id needs a title" }
    require(steps.isNotEmpty()) { "The tutorial $id needs at least one step" }
    return Tutorial(id, version, role, title, scenario, actors.toList(), steps.toList())
  }
}

/**
 * The practice flows the app ships, which the host offers per role.
 *
 * @property all Every flow, with unique ids.
 * @throws IllegalArgumentException If two flows share an id.
 */
class TutorialCatalog(val all: List<Tutorial>) {
  init {
    require(all.map { it.id }.toSet().size == all.size) { "Tutorial ids must be unique" }
  }

  /** The flows [role] plays, in order. */
  fun forRole(role: Role): List<Tutorial> = all.filter { it.role == role }

  companion object {
    /** The app's flows. */
    val App = TutorialCatalog(listOf(ExplorerFirstQuest, VenueFirstQuest))
  }
}
