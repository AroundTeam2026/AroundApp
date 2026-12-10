// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Figma roles without a direct Material equivalent.
 *
 * @property accentText Text and icons in the brand colour: purple in light mode, cream in dark
 *   mode, where purple would be hard to read.
 * @property panel The background of sections and inset areas, set apart from the screen's.
 * @property lavender The light purple of icon tiles.
 * @property sage The teal of icon tiles and highlighted text, lighter in dark mode.
 * @property babyBlue The light teal of icon tiles.
 * @property mapLabel The labels drawn on a map.
 */
@Immutable
data class AroundThemeColors(
    val accentText: Color,
    val panel: Color,
    val lavender: Color,
    val sage: Color,
    val babyBlue: Color,
    val mapLabel: Color,
)

/** The extra roles in light mode. */
internal val LightThemeColors =
    AroundThemeColors(
        accentText = AroundColors.Purple,
        panel = AroundColors.Panel,
        lavender = AroundColors.Lavender,
        sage = AroundColors.Sage,
        babyBlue = AroundColors.BabyBlue,
        mapLabel = AroundColors.MapLabel,
    )

/** The extra roles in dark mode. */
internal val DarkThemeColors =
    AroundThemeColors(
        accentText = AroundColors.Cream,
        panel = AroundColors.DarkPanel,
        lavender = AroundColors.DarkLavender,
        sage = AroundColors.Secondary,
        babyBlue = AroundColors.DarkBabyBlue,
        mapLabel = AroundColors.DarkMapLabel,
    )

/** The extra roles [AroundAppTheme] set; read them through [AroundTheme.colors]. */
internal val LocalAroundThemeColors = staticCompositionLocalOf { LightThemeColors }

/** Whether [AroundAppTheme] is dark; read it through [AroundTheme.isDark]. */
internal val LocalAroundDarkTheme = staticCompositionLocalOf { false }

/** What the theme in use adds to `MaterialTheme`, read the same way. */
object AroundTheme {
  /** Figma's extra colour roles, light or dark with the theme. */
  val colors: AroundThemeColors
    @Composable @ReadOnlyComposable get() = LocalAroundThemeColors.current

  /** Whether the theme is the dark one, which a screen forcing dark mode also sets. */
  val isDark: Boolean
    @Composable @ReadOnlyComposable get() = LocalAroundDarkTheme.current
}
