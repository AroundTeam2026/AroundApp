// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Shared UI styles read from the light and dark mockups; unspecified line height means Figma Auto.
 *
 * The helpers that build them live in here, not beside [Typography]: else reading a style before
 * the theme ever ran would build [Typography] from styles that don't exist yet.
 */
object AroundTextStyles {
  /**
   * Creates a bold Bricolage Grotesque heading using Figma text metrics.
   *
   * @param size Font size in sp.
   * @param height Line height in sp; null preserves Figma Auto line height.
   * @param tracking Letter spacing in sp; defaults to -3% of the font size.
   */
  private fun heading(size: Int, height: Int? = null, tracking: Double = -size * 0.03) =
      TextStyle(
          fontFamily = AroundFonts.Title,
          fontWeight = FontWeight.Bold,
          fontSize = size.sp,
          lineHeight = height?.sp ?: TextUnit.Unspecified,
          letterSpacing = tracking.sp,
      )

  /**
   * Creates an Instrument Sans body or control style with zero letter spacing.
   *
   * @param size Font size in sp.
   * @param height Line height in sp; null preserves Figma Auto line height.
   * @param weight Font weight for the text's role in the design.
   */
  private fun body(size: Int, height: Int? = null, weight: FontWeight = FontWeight.Normal) =
      TextStyle(
          fontFamily = AroundFonts.Body,
          fontWeight = weight,
          fontSize = size.sp,
          lineHeight = height?.sp ?: TextUnit.Unspecified,
          letterSpacing = 0.sp,
      )

  /** The largest title. */
  val Hero = heading(38, 41)
  /** The title of a setup step, and of the Profile tabs. */
  val SetupTitle = heading(32, 35)
  /** The title of a tab or screen, such as the Dashboard. */
  val PageTitle = heading(30)
  /** The quest's title on its details. */
  val QuestTitle = heading(28, 31, tracking = 0.0)
  /** As [PageTitle], with a set line height for titles that wrap. */
  val EmptyPageTitle = heading(30, 33)
  /** The title of a sheet or an empty state. */
  val SheetTitle = heading(24, 26)
  /** The title of a smaller area, such as the map's nearby quests. */
  val OverlayTitle = heading(22, tracking = 0.0)
  /** The initials in a large avatar. */
  val AvatarLarge = heading(20, tracking = 0.0)
  /** The heading of a section or card. */
  val CardHeading = heading(20, tracking = 0.0)
  /** A party code, spaced out so each character reads apart. */
  val PartyCode = heading(26, tracking = 2.08)
  /** The initials in a small avatar. */
  val AvatarSmall = heading(13, tracking = 0.0)
  /** The app's tagline on Welcome. */
  val Tagline = body(17)
  /** Running text that explains a whole screen. */
  val BodyLarge = body(16, 24)
  /** Text typed in a field of several lines. */
  val TextArea = body(16, 23)
  /** Text typed in a field of one line. */
  val FieldValue = body(16)
  /** A description of several lines. */
  val Description = body(15, 22)
  /** What a reward consists of. */
  val RewardDetails = body(15, 21)
  /** Standard text. */
  val Body = body(15)
  /** Smaller running text, of several lines. */
  val BodyMedium = body(14, 20)
  /** Smaller text on one line. */
  val InlineBody = body(14)
  /** Secondary text under a title or field. */
  val Caption = body(13)
  /** Secondary text of several lines, in a row or card. */
  val RowDescription = body(13, 18)
  /** The smallest running text, such as a hint. */
  val Small = body(12)
  /** A chat message's text. */
  val ChatMessage = body(15, 20)
  /** The time under a chat message. */
  val Timestamp = body(11)
  /** The label of a button. */
  val Button = body(16, weight = FontWeight.SemiBold)
  /** The title of a card, and of a screen's top bar. */
  val CardTitle = body(17, weight = FontWeight.SemiBold)
  /** The title of a row in a list. */
  val RowTitle = body(16, weight = FontWeight.SemiBold)
  /** A title inside a card or banner. */
  val Subtitle = body(15, weight = FontWeight.SemiBold)
  /** The line under a chat row's name, such as the quest the chat is about. */
  val RowSubtitle = body(13, weight = FontWeight.Medium)
  /** The label above a field, and of small controls. */
  val FieldLabel = body(14, weight = FontWeight.SemiBold)
  /** A short note that stands out, such as the step of a setup. */
  val Helper = body(13, weight = FontWeight.SemiBold)
  /** The text of a badge or status. */
  val Badge = body(12, weight = FontWeight.SemiBold)
  /** The smallest label, such as a tag. */
  val Label = body(11, weight = FontWeight.SemiBold)
  /** The label of a chip. */
  val Chip = body(14, weight = FontWeight.Medium)
  /** The label of a filter. */
  val FilterChip = body(13, weight = FontWeight.Medium)
  /** A place's name drawn on a map. */
  val MapLabel =
      TextStyle(
          fontFamily = AroundFonts.Title,
          fontWeight = FontWeight.Medium,
          fontSize = 11.sp,
          letterSpacing = 0.44.sp,
      )
  /** The name of a lake or river drawn on a map, widely spaced. */
  val MapWaterLabel = MapLabel.copy(fontSize = 13.sp, letterSpacing = 3.12.sp)
}

/** The [AroundTextStyles] as Material's text roles, for `MaterialTheme.typography`. */
val Typography =
    Typography(
        displayLarge = AroundTextStyles.Hero,
        displayMedium = AroundTextStyles.SetupTitle,
        displaySmall = AroundTextStyles.EmptyPageTitle,
        headlineLarge = AroundTextStyles.SetupTitle,
        headlineMedium = AroundTextStyles.PageTitle,
        headlineSmall = AroundTextStyles.SheetTitle,
        titleLarge = AroundTextStyles.CardTitle,
        titleMedium = AroundTextStyles.Subtitle,
        titleSmall = AroundTextStyles.FieldLabel,
        bodyLarge = AroundTextStyles.BodyLarge,
        bodyMedium = AroundTextStyles.BodyMedium,
        bodySmall = AroundTextStyles.Caption,
        labelLarge = AroundTextStyles.Button,
        labelMedium = AroundTextStyles.Chip,
        labelSmall = AroundTextStyles.Badge,
    )
