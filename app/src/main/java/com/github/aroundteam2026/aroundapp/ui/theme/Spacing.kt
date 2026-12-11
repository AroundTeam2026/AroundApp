// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.ui.unit.dp

/** Repeated Figma gaps and insets; screen-specific geometry stays with each screen. */
object AroundSpacing {
  /** The thin padding above and below a small label. */
  val Hairline = 1.dp
  /** Between lines that belong together, such as a title and its caption. */
  val ExtraSmall = 4.dp
  /** Between an element and its label. */
  val Small = 8.dp
  /** Between the elements of a row or a list. */
  val Medium = 12.dp
  /** Inside cards, and between their parts. */
  val Large = 16.dp
  /** Between the sections of a screen. */
  val ExtraLarge = 24.dp
  /** Below the last element of a full-screen step. */
  val ScreenBottom = 32.dp
  /** Inside the roomier cards. */
  val CardPadding = 18.dp
  /** Between the content and the sides of the screen. */
  val ScreenHorizontal = ExtraLarge
  /** Between small elements side by side, such as an icon and its text. */
  val SegmentGap = 6.dp
  /** Between the elements of a dense group, such as stacked buttons. */
  val CompactGap = 10.dp
  /** Inside banners and other small containers. */
  val InsetPadding = 14.dp
  /** Between the parts of a form or sheet. */
  val SectionGap = 20.dp
  /** Around a navigation bar's items. */
  val NavigationPadding = 22.dp
  /** Below the title or icon that opens a setup step. */
  val SetupGap = 28.dp
  /** Around a screen's heading, when it stands apart. */
  val HeadingGap = 36.dp
  /** Above the first element of a full-screen step. */
  val ScreenTop = 48.dp
  /** Above the first element of the auth screens. */
  val HeroTop = 56.dp
  /** Around a full-screen title. */
  val HeroGap = ScreenTop
  /** Around a sheet's handle. */
  val SheetHandleGap = CardPadding
}
