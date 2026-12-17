// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.testTag
import com.github.aroundteam2026.aroundapp.resources.C

/**
 * An element of a real screen that a tutorial step can point at or wait for.
 *
 * @property tag the element's test tag, which tests use to find it.
 */
enum class TutorialTarget(val tag: String) {
  MAP_TAB(C.Tag.MAP_TAB),
  NEARBY_QUESTS(C.Tag.NEARBY_BUTTON),
  NEARBY_QUEST_CARD(C.Tag.NEARBY_CARD),
  ACCEPT_QUEST(C.Tag.ACCEPT_QUEST_BUTTON),
  VENUE_QUESTS_TAB(C.Tag.VENUE_QUESTS_TAB),
  NEW_QUEST(C.Tag.VENUE_QUESTS_CREATE_FIRST),
  QUEST_TITLE(C.Tag.CREATE_QUEST_TITLE),
  QUEST_DESCRIPTION(C.Tag.CREATE_QUEST_DESCRIPTION),
  QUEST_REQUIREMENTS(C.Tag.CREATE_QUEST_REQUIREMENTS),
  TEXT_PROOF(C.Tag.CREATE_QUEST_PROOF_TEXT),
  PUBLISH_QUEST(C.Tag.CREATE_QUEST_SUBMIT),
  DASHBOARD_TAB(C.Tag.VENUE_DASHBOARD_TAB),
  APPROVE_BOOKING(C.Tag.DASHBOARD_ROW_APPROVE),
  /** Approve in the dialog that asks before approving a booking (#1093). */
  CONFIRM_APPROVE_BOOKING(C.Tag.DASHBOARD_ROW_APPROVE_CONFIRM),
  SUBMIT_PROOF(C.Tag.SUBMIT_PROOF_BUTTON),
  PROOF_ANSWER(C.Tag.COMPLETION_ANSWER),
  SEND_PROOF(C.Tag.COMPLETION_SUBMIT),
  /** A proof on the venue's dashboard, whose row's tag is this one followed by the proof's id. */
  OPEN_PROOF(C.Tag.DASHBOARD_PROOF_ROW),
  APPROVE_PROOF(C.Tag.REVIEW_PROOF_APPROVE),
}

/**
 * Where each [TutorialTarget] on screen is, as `Modifier.tutorialTarget` reports it. A tutorial
 * provides one through [LocalTutorialTargets]; its steps wait on [visible], and its overlay
 * highlights [boundsOf] a step's target.
 */
@Stable
class TutorialTargets {
  private val bounds = mutableStateMapOf<TutorialTarget, Rect>()

  /** The targets on screen right now. */
  val visible: Set<TutorialTarget>
    get() = bounds.keys.toSet()

  /** Where [target] is in the window, or null when it isn't on screen. */
  fun boundsOf(target: TutorialTarget): Rect? = bounds[target]

  // ponytail: one element per target; if two are on screen at once, the last one placed wins
  internal fun place(target: TutorialTarget, window: Rect) {
    if (window.isEmpty) bounds.remove(target) else bounds[target] = window
  }

  internal fun remove(target: TutorialTarget) {
    bounds.remove(target)
  }
}

/** The targets of the tutorial running, or null outside a tutorial. */
val LocalTutorialTargets = staticCompositionLocalOf<TutorialTargets?> { null }

/**
 * Marks this element as [target]: in a tutorial, it reports where the element is while it's on
 * screen, and that it's gone once it leaves. Outside a tutorial, it does nothing.
 */
fun Modifier.tutorialTarget(target: TutorialTarget): Modifier = this then TargetElement(target)

/**
 * Gives this element the test tag [tag] and, if a [TutorialTarget] has that tag, marks the element
 * as that target ([tutorialTarget]). Lets a shared component that takes its tag as a parameter
 * become a target without a second parameter.
 */
fun Modifier.testTagAndTarget(tag: String): Modifier {
  val target = TutorialTarget.entries.find { it.tag == tag }
  return testTag(tag).let { if (target == null) it else it.tutorialTarget(target) }
}

private data class TargetElement(val target: TutorialTarget) : ModifierNodeElement<TargetNode>() {
  override fun create() = TargetNode(target)

  override fun update(node: TargetNode) = node.retarget(target)

  override fun InspectorInfo.inspectableProperties() {
    name = "tutorialTarget"
    value = target
  }
}

private class TargetNode(private var target: TutorialTarget) :
    Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
  /** The tutorial's targets this element last reported to, to take it out when it leaves. */
  private var targets: TutorialTargets? = null

  /** Reports the element as [new] from now on, at once: it may not move, so no layout follows. */
  fun retarget(new: TutorialTarget) {
    targets?.remove(target)
    target = new
    if (targets != null) onGloballyPositioned(requireLayoutCoordinates())
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    targets = currentValueOf(LocalTutorialTargets)
    // Clipped to the window, so an element scrolled out of it is empty, which isn't on screen
    targets?.place(target, coordinates.boundsInWindow())
  }

  override fun onDetach() {
    targets?.remove(target)
  }
}
