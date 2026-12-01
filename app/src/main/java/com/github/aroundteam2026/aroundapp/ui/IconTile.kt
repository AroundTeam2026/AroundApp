// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/**
 * An [icon] centred on a tile, e.g. the bell above the notification explanation. The icon is
 * decorative: the text next to it always says the same thing.
 *
 * @param icon the drawable to show.
 * @param size the tile's side.
 * @param iconSize the icon's side.
 * @param color the tile's colour.
 * @param shape the tile's shape, e.g. a circle or rounded square.
 * @param tint the icon's colour.
 */
@Composable
fun IconTile(
    @DrawableRes icon: Int,
    size: Dp,
    iconSize: Dp,
    color: Color,
    shape: Shape,
    tint: Color,
    modifier: Modifier = Modifier,
) {
  Box(modifier.size(size).background(color, shape), contentAlignment = Alignment.Center) {
    Icon(painterResource(icon), null, Modifier.size(iconSize), tint = tint)
  }
}
