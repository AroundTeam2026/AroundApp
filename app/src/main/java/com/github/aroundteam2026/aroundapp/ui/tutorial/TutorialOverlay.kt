// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/** The banner's top row, as tall as a touch target, with "Leave" or without. */
private val HeaderHeight = 48.dp

/**
 * Below this height, as on a phone in landscape (about 410 dp), the banner puts its button beside
 * its text, to leave the screen under it enough room.
 */
private val ShortHeight = 450.dp

/** How wide "Finish" is beside the text. */
private val ShortFinishWidth = 160.dp

/** The gap between a target and its highlight, on each side. */
private val HighlightGap = 6.dp

/** The width of the highlight's ring. */
private val HighlightWidth = 3.dp

/** How far the highlight's glow spreads. */
private val HighlightGlow = 7.dp

/** How strong the highlight's glow is. */
private const val GLOW_ALPHA = 0.35f

/**
 * A tutorial step over a real screen: the banner on top, which pushes [content] down, and a
 * highlight around the step's target, which never blocks taps.
 *
 * @param step the step shown, from 1.
 * @param steps how many steps the tutorial has.
 * @param instruction what the user should do now.
 * @param finished true once the last step is done: the banner offers "Finish" instead of "Leave".
 * @param target where the step's target is in the window, as [TutorialTargets.boundsOf] gives it,
 *   or null to highlight nothing.
 * @param onLeave ends the tutorial before its end.
 * @param onFinish ends the tutorial once [finished].
 * @param content the real screen.
 */
@Composable
fun TutorialOverlay(
    step: Int,
    steps: Int,
    instruction: String,
    finished: Boolean,
    target: Rect?,
    onLeave: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
  BoxWithConstraints(modifier) {
    val short = maxHeight < ShortHeight
    Column {
      TutorialBanner(step, steps, instruction, finished, short, onLeave, onFinish)
      // Where the screen starts in the window, to draw the highlight in its coordinates
      var origin by remember { mutableStateOf(Offset.Zero) }
      Box(
          Modifier.weight(1f)
              .fillMaxWidth()
              // The banner is under the status bar, so the screen doesn't leave room for it again
              .consumeWindowInsets(WindowInsets.statusBars)
              .onGloballyPositioned { origin = it.positionInWindow() }
      ) {
        content()
        if (target != null) TutorialHighlight(target.translate(-origin))
      }
    }
  }
}

/**
 * Says it's practice, which step it is and what to do, with "Leave", or "Finish" at the end. On a
 * [short] screen, the button is beside the text.
 */
@Composable
private fun TutorialBanner(
    step: Int,
    steps: Int,
    instruction: String,
    finished: Boolean,
    short: Boolean,
    onLeave: () -> Unit,
    onFinish: () -> Unit,
) {
  val banner =
      Modifier.fillMaxWidth()
          .background(AroundTheme.colors.lavender)
          .windowInsetsPadding(WindowInsets.statusBars)
          // In landscape, the navigation bar or the camera can be on either side
          .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
          .padding(
              start = AroundSpacing.ExtraLarge,
              end = AroundSpacing.ExtraLarge,
              top = if (short) AroundSpacing.ExtraSmall else AroundSpacing.Small,
              bottom = if (short) AroundSpacing.Small else AroundSpacing.Large,
          )
          .testTag(C.Tag.TUTORIAL_BANNER)
          // Read out as one, each time the step changes; the buttons stay apart
          .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
  if (short) {
    Row(
        banner,
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f)) {
        StepText(step, steps)
        InstructionText(instruction)
      }
      if (finished) FinishButton(onFinish, Modifier.width(ShortFinishWidth))
      else LeaveButton(onLeave)
    }
  } else {
    Column(
        banner,
        verticalArrangement =
            Arrangement.spacedBy(if (finished) AroundSpacing.Small else AroundSpacing.ExtraSmall),
    ) {
      Row(Modifier.heightIn(min = HeaderHeight), verticalAlignment = Alignment.CenterVertically) {
        StepText(step, steps, Modifier.weight(1f))
        if (!finished) LeaveButton(onLeave)
      }
      InstructionText(instruction)
      if (finished) FinishButton(onFinish)
    }
  }
}

@Composable
private fun StepText(step: Int, steps: Int, modifier: Modifier = Modifier) {
  Text(
      stringResource(R.string.tutorial_step, step, steps),
      modifier,
      style = AroundTextStyles.Small,
      color = AroundTheme.colors.accentText,
  )
}

@Composable
private fun InstructionText(instruction: String) {
  Text(
      instruction,
      style = AroundTextStyles.BodyLarge,
      color = MaterialTheme.colorScheme.onBackground,
  )
}

@Composable
private fun LeaveButton(onLeave: () -> Unit) {
  AroundTextButton(onClick = onLeave, modifier = Modifier.testTag(C.Tag.TUTORIAL_LEAVE)) {
    Text(stringResource(R.string.tutorial_leave), style = AroundTextStyles.Button)
  }
}

@Composable
private fun FinishButton(onFinish: () -> Unit, modifier: Modifier = Modifier) {
  AroundButton(
      stringResource(R.string.tutorial_finish),
      onClick = onFinish,
      modifier = modifier.testTag(C.Tag.TUTORIAL_FINISH),
  )
}

/**
 * A ring with a soft glow around [target], given in its parent's coordinates. Nothing in it takes
 * taps, so they reach the target under it.
 */
@Composable
private fun TutorialHighlight(target: Rect) {
  val density = LocalDensity.current
  val ring = with(density) { target.inflate(HighlightGap.toPx()) }
  val size = with(density) { DpSize(ring.width.toDp(), ring.height.toDp()) }
  val shape = MaterialTheme.shapes.large
  Box(
      Modifier.offset { ring.topLeft.round() }
          // Not capped by the screen's width, so the ring goes all around a full-width target
          .wrapContentSize(Alignment.TopStart, unbounded = true)
          .size(size)
          .testTag(C.Tag.TUTORIAL_HIGHLIGHT)
          .border(HighlightWidth, AroundTheme.colors.accentText, shape)
  ) {
    // The glow is a blurred copy of the ring; without blur (before Android 12) the ring covers it
    Box(
        Modifier.matchParentSize()
            .blur(HighlightGlow, BlurredEdgeTreatment.Unbounded)
            .border(
                HighlightWidth,
                MaterialTheme.colorScheme.primary.copy(alpha = GLOW_ALPHA),
                shape,
            )
    )
  }
}
