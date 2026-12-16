// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.github.aroundteam2026.aroundapp.model.AppContainer

/**
 * The [AppContainer] the screens below read their repositories from. It has no default, so a screen
 * shown without one fails at once instead of quietly reaching Firebase: `MainActivity` provides the
 * app's, and a test the `TestAppContainer`.
 */
val LocalAppContainer =
    staticCompositionLocalOf<AppContainer> {
      error(
          "No AppContainer provided: wrap the screen in CompositionLocalProvider(LocalAppContainer provides ...)"
      )
    }
