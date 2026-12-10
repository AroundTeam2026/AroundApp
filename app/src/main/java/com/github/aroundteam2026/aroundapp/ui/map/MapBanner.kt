// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.map

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.aroundteam2026.aroundapp.ui.StatusBanner
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonLabel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.CompactButton

/** The banner button's least height, as in Figma; it grows when its label wraps. */
internal val BANNER_BUTTON_HEIGHT = 44.dp
private val MAP_BANNER_ELEVATION = 8.dp

/**
 * A card at the top of the map that says why the map shows less than usual, with a button that
 * fixes it, as the location banner in Figma: an [icon] tile, a [title] over a [caption], and an
 * [action] button.
 *
 * @param onAction Called when the explorer taps the [action] button, tagged [actionTag].
 * @param actionEnabled Whether the [action] button can be tapped.
 * @param isError Whether something failed: the card is then outlined, and its title and icon are
 *   drawn, in the theme's error colour.
 */
@Composable
internal fun MapBanner(
    @DrawableRes icon: Int,
    title: String,
    caption: String,
    action: String,
    onAction: () -> Unit,
    actionTag: String,
    modifier: Modifier = Modifier,
    actionEnabled: Boolean = true,
    isError: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  StatusBanner(
      icon,
      title,
      caption,
      applyShadow = { shape ->
        shadow(
            MAP_BANNER_ELEVATION,
            shape,
            ambientColor = AroundColors.BannerShadow,
            spotColor = AroundColors.BannerShadow,
        )
      },
      modifier = modifier,
      isError = isError,
  ) {
    // 44 dp, as in Figma, rather than Material's 48 dp touch target, until its label wraps
    CompactButton {
      Button(
          onAction,
          Modifier.testTag(actionTag).heightIn(min = BANNER_BUTTON_HEIGHT),
          enabled = actionEnabled,
          shape = AroundCorners.InsetField,
          colors =
              ButtonDefaults.buttonColors(
                  containerColor = colors.tertiary,
                  contentColor = colors.onTertiary,
              ),
          contentPadding = PaddingValues(horizontal = AroundSpacing.InsetPadding),
      ) {
        AroundButtonLabel(action, style = AroundTextStyles.FieldLabel)
      }
    }
  }
}
