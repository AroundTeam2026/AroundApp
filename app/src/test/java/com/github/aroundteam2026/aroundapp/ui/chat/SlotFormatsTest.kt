// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** Tests the chat's day and time formats, and the [slotFormat] they're built on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class SlotFormatsTest {
  @get:Rule val compose = createComposeRule()

  // Android can pick pattern letters java.time can't read: on some Android versions the day period
  // "B" of Traditional Chinese, here the "b" (AM, PM, noon or midnight) that even the test JDK's
  // java.time rejects with "Unknown pattern letter: b". The slot's formats must still read them.
  @Test
  fun aSlotFormatReadsPatternLettersJavaTimeDoesNot() {
    // The premise: if java.time ever learns "b", this test no longer proves anything
    assertThrows(IllegalArgumentException::class.java) { DateTimeFormatter.ofPattern("h:mm b") }
    val time = slotFormat("hmb", Locale.ENGLISH, UTC).format(Date(SLOT))

    // Checked in parts, as the space before AM varies
    assertTrue(time, time.startsWith("8:00") && time.endsWith("AM"))
  }

  // Traditional Chinese on the 12-hour clock puts the day period before the time
  @Test
  fun inTraditionalChineseOnThe12HourClockTheTimeFormatShowsTheTime() {
    val time = SlotFormats(Locale.TRADITIONAL_CHINESE, false, UTC).time.format(Date(SLOT))

    assertTrue(time, "8:00" in time)
  }

  // The phone's 12-hour setting adds AM or PM, through the formats the chat really uses; checked
  // in parts, as the space before it varies
  @Test
  fun onThePhones12HourClockTheTimeFormatSaysAmOrPm() {
    ShadowSettings.set24HourTimeFormat(false)
    var formats: SlotFormats? = null
    compose.setContent { formats = rememberSlotFormats(UTC) }
    compose.waitForIdle()

    val time = checkNotNull(formats).time.format(Date(SLOT))

    assertTrue(time, time.startsWith("8:00") && time.endsWith("AM"))
  }

  // The day follows the phone's language, here German
  @Test
  fun inGermanTheDayFormatShowsTheGermanDay() {
    val day = SlotFormats(Locale.GERMAN, true, UTC).day.format(Date(SLOT + 2 * DAY))

    assertTrue(day, "17. Jan" in day)
  }

  private companion object {
    /** 15 January 2027, 08:00 UTC. */
    const val SLOT = 1_800_000_000_000L
    const val DAY = 86_400_000L
    val UTC: ZoneOffset = ZoneOffset.UTC
  }
}
