// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext

/**
 * Provides shared typography, shapes and the light or dark brand palette.
 *
 * Opting into dynamic colors on Android 12+ changes Material colors only. [AroundTheme.colors]
 * continues to provide the brand palette for the selected light or dark mode.
 *
 * @param darkTheme Whether to use the dark palette; follows the phone's setting unless given.
 * @param dynamicColor Takes Material colours from the wallpaper on Android 12 and later. Off by
 *   default, so the app keeps the Figma palette.
 */
@Composable
fun AroundAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
  val colorScheme =
      when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
          val context = LocalContext.current
          if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
      }

  CompositionLocalProvider(
      LocalAroundThemeColors provides if (darkTheme) DarkThemeColors else LightThemeColors,
      LocalAroundDarkTheme provides darkTheme,
  ) {
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AroundShapes,
        content = content,
    )
  }
}
