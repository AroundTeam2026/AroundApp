// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme

/** How many numbered steps each practice has. */
internal const val PRACTICE_STEPS = 4

/**
 * One step of a practice: a banner saying it's practice, which [step] it is and what to do
 * ([text]), over the real screen in [content]. "Leave" ends the practice early; once [finished],
 * "Finish" ends it instead.
 */
@Composable
internal fun PracticeFrame(
    step: Int,
    text: String,
    finished: Boolean,
    onEnd: () -> Unit,
    content: @Composable () -> Unit,
) {
  Column(Modifier.fillMaxSize()) {
    Surface(color = AroundTheme.colors.lavender) {
      Column(
          Modifier.fillMaxWidth()
              .windowInsetsPadding(
                  WindowInsets.safeDrawing.only(
                      WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                  )
              )
              .padding(horizontal = AroundSpacing.ScreenHorizontal, vertical = AroundSpacing.Medium)
              .testTag(C.Tag.PRACTICE_BANNER)
      ) {
        // As tall with or without "Leave", so the banner doesn't jump on the last step
        Row(
            Modifier.heightIn(min = BANNER_ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
              stringResource(R.string.practice_step, step, PRACTICE_STEPS),
              style = AroundTextStyles.Small,
              color = AroundTheme.colors.accentText,
              modifier = Modifier.weight(1f),
          )
          if (!finished) {
            AroundTextButton(onClick = onEnd, modifier = Modifier.testTag(C.Tag.PRACTICE_LEAVE)) {
              Text(stringResource(R.string.practice_leave), style = AroundTextStyles.Button)
            }
          }
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(C.Tag.PRACTICE_TEXT),
        )
        if (finished) {
          Spacer(Modifier.height(AroundSpacing.Medium))
          AroundButton(
              stringResource(R.string.practice_finish),
              onClick = onEnd,
              modifier = Modifier.testTag(C.Tag.PRACTICE_FINISH),
          )
        }
      }
    }
    // The banner already keeps clear of the status bar, so the screen below doesn't again
    Box(
        Modifier.weight(1f)
            .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
    ) {
      content()
    }
  }
}

private val BANNER_ROW_HEIGHT = 48.dp
