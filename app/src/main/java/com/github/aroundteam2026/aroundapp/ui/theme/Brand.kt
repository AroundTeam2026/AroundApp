// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.github.aroundteam2026.aroundapp.R

// The design's raw tokens; AroundAppTheme maps them to Material roles.

/**
 * The design's colours. Screens usually read them through `MaterialTheme.colorScheme` or
 * [AroundTheme.colors], which pick the light or dark one. Used directly, a colour stays the same in
 * both modes.
 */
object AroundColors {
  /** The brand purple: primary actions, rewards. */
  val Purple = Color(0xFF4D0092)
  /** A deeper [Purple], for text on the fixed purple containers. */
  val PrimaryDark = Color(0xFF36006A)
  /** The teal of the venue's avatar, its ring on the map and distances. */
  val Tertiary = Color(0xFF5EA89D)
  /** The light teal of the secondary role, and of [AroundThemeColors.sage] in dark mode. */
  val Secondary = Color(0xFF62BAAD)
  /** The light green behind sections, set apart from the cream background. */
  val Panel = Color(0xFFF6F8DE)
  /** The light purple of icon tiles and highlighted containers. */
  val Lavender = Color(0xFFF3E8FF)
  /** The light teal of icon tiles and the selected tab. */
  val BabyBlue = Color(0xFFDDF1EE)
  /** The brown of map labels, and one of the explorers' marker colours. */
  val MapLabel = Color(0xFF8A7560)
  /** The deep teal of icon tiles and highlighted text, readable on light surfaces. */
  val Sage = Color(0xFF3E8C80)
  /** Errors and destructive actions. */
  val Error = Color(0xFFA3312A)
  /** The cream background, and text on purple; main text in dark mode. */
  val Cream = Color(0xFFFDFFE8)
  /** Cards and sheets, above the cream. */
  val Paper = Color(0xFFFFFFF6)
  /** Main text; the background in dark mode. */
  val Ink = Color(0xFF2D2D2D)
  /** Secondary text. */
  val InkMuted = Color(0xFF6E6C66)
  /** Hairlines and outlines. */
  val Line = Color(0xFFE3E5CF)
  // Dark mode, lightened so cards, panels and buttons stand apart from the background (#564)
  /** The brand purple in dark mode: [Purple] would blend into the dark surfaces. */
  val DarkPurple = Color(0xFF8E52D6)
  /** Cards and sheets in dark mode, above the [Ink] background. */
  val DarkSurface = Color(0xFF3F3F3F)
  /** Secondary text in dark mode. */
  val DarkMuted = Color(0xFFB5B6A6)
  /** Hairlines and outlines in dark mode. */
  val DarkLine = Color(0xFF585658)
  /** [Panel] in dark mode. */
  val DarkPanel = Color(0xFF3A3A3A)
  /** [Lavender] in dark mode. */
  val DarkLavender = Color(0xFF533B73)
  /** [BabyBlue] in dark mode. */
  val DarkBabyBlue = Color(0xFF2F4744)
  /** [MapLabel] in dark mode. */
  val DarkMapLabel = Color(0xFFC9B8A4)
  /** [Error] in dark mode, lighter to stay readable. */
  val DarkError = Color(0xFFE5736B)
  // Shadow tints, which Figma keeps the same in light and dark mode
  /** Under the address search bar. */
  val AddressShadow = Color(0x266B5947)
  /** Under the map's banners and the offline one. */
  val BannerShadow = Color(0x296B5947)
  /** Under the map's nearby quests. */
  val OverlayShadow = Color(0x2E1F142E)
  /** Under the bar with the Around wordmark. */
  val HeaderShadow = Color(0x1F1F142E)
  /** Under the quest cards of the Quests tab. */
  val CardShadow = Color(0x24000000)
}

/** The design's fonts: Bricolage Grotesque for titles, Instrument Sans for everything else. */
@OptIn(ExperimentalTextApi::class)
object AroundFonts {
  /** Titles in bold and illustrated map labels in medium. */
  val Title =
      FontFamily(
          Font(
              R.font.venue_bricolage_grotesque,
              weight = FontWeight.Bold,
              variationSettings =
                  FontVariation.Settings(
                      FontVariation.weight(700),
                      FontVariation.Setting("wdth", 100f),
                      FontVariation.opticalSizing(14.sp),
                  ),
          ),
          Font(
              R.font.venue_bricolage_grotesque,
              weight = FontWeight.Medium,
              variationSettings =
                  FontVariation.Settings(
                      FontVariation.weight(500),
                      FontVariation.Setting("wdth", 100f),
                      FontVariation.opticalSizing(14.sp),
                  ),
          ),
      )

  /** Body text and controls, in regular, medium and semibold weights. */
  val Body =
      FontFamily(
          Font(
              R.font.venue_instrument_sans,
              weight = FontWeight.Normal,
              variationSettings =
                  FontVariation.Settings(
                      FontVariation.weight(400),
                      FontVariation.Setting("wdth", 100f),
                  ),
          ),
          Font(
              R.font.venue_instrument_sans,
              weight = FontWeight.SemiBold,
              variationSettings =
                  FontVariation.Settings(
                      FontVariation.weight(600),
                      FontVariation.Setting("wdth", 100f),
                  ),
          ),
          Font(
              R.font.venue_instrument_sans,
              weight = FontWeight.Medium,
              variationSettings =
                  FontVariation.Settings(
                      FontVariation.weight(500),
                      FontVariation.Setting("wdth", 100f),
                  ),
          ),
      )
}
