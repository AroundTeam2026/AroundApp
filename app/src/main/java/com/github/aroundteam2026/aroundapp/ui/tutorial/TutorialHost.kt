// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.AroundApp
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalOpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.OpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.VenueEntry
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileScreen
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileSetupViewModel
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityViewModel
import kotlinx.coroutines.flow.first

/**
 * Shows the tutorial [tutorials] plays, if any, otherwise [content]. A tutorial is its role's real
 * home on the sandbox, under the banner that says what to do (docs/tutorials.md).
 *
 * @param onEnd called when the user leaves or finishes it, just before [content] is shown again.
 * @param home draws the home the tutorial is played on; tests pass their own.
 */
@Composable
fun TutorialHost(
    tutorials: TutorialSessionViewModel,
    onEnd: () -> Unit,
    home: @Composable (TutorialSession) -> Unit = { TutorialHome(it) },
    content: @Composable () -> Unit,
) {
  val state by tutorials.state.collectAsStateWithLifecycle()
  when (val now = state) {
    TutorialSessionState.Idle -> content()
    TutorialSessionState.Starting ->
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(C.Tag.TUTORIAL_LOADING),
            contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
    is TutorialSessionState.Playing ->
        PlayedTutorial(
            now.session,
            onLeave = {
              onEnd()
              tutorials.leave()
            },
            onFinish = {
              // The real app only comes back once the session really ends
              if (now.session.runner.uiState.value.isComplete) {
                onEnd()
                tutorials.finish()
              }
            },
            home,
        )
  }
}

/** [home] on the sandbox of [session], with the step the user is on over it. */
@Composable
private fun PlayedTutorial(
    session: TutorialSession,
    onLeave: () -> Unit,
    onFinish: () -> Unit,
    home: @Composable (TutorialSession) -> Unit,
) {
  val ui by session.runner.uiState.collectAsStateWithLifecycle()
  val targets = remember(session) { TutorialTargets() }
  LaunchedEffect(session, targets) {
    snapshotFlow { targets.visible }.collect { session.visibleTargets.value = it }
  }
  // "Log out" only signs out of the sandbox, where there is no one else to be: back to the real app
  val leave by rememberUpdatedState(onLeave)
  LaunchedEffect(session) {
    session.container.auth.currentUserId.first { it == null }
    leave()
  }
  CompositionLocalProvider(
      LocalAppContainer provides session.container,
      LocalViewModelStoreOwner provides session,
      LocalTutorialTargets provides targets,
      // A real notification tapped meanwhile waits for the real home, instead of opening in here
      LocalOpenedRoute provides remember(session) { OpenedRoute() },
  ) {
    val step = ui.step
    TutorialOverlay(
        step = (ui.stepIndex + 1).coerceAtMost(ui.stepCount),
        steps = ui.stepCount,
        instruction = stringResource(step?.instruction ?: R.string.tutorial_done),
        finished = ui.isComplete,
        target = step?.target?.let(targets::boundsOf),
        onLeave = onLeave,
        onFinish = onFinish,
    ) {
      home(session)
    }
  }
}

/** The real home of the role that plays [session]. */
@Composable
private fun TutorialHome(session: TutorialSession) {
  val signOut = session.container.auth::signOut
  when (session.tutorial.role) {
    Role.EXPLORER ->
        AroundApp(
            explorerUid = session.uid,
            onSignOut = signOut,
            profileScreen = { openHistory ->
              val container = session.container
              ProfileScreen(
                  signOut,
                  viewModel(factory = ProfileSetupViewModel.factory(container, session.uid)),
                  viewModel(factory = VisibilityViewModel.factory(container, session.uid)),
                  openHistory,
              )
            },
        )
    Role.VENUE -> VenueEntry(session.uid, onSignOut = signOut, homeGate = { it() })
  }
}
