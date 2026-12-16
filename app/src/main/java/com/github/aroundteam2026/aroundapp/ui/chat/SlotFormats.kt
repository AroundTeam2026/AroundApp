// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.icu.text.DateFormat as IcuDateFormat
import android.icu.util.TimeZone as IcuTimeZone
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.github.aroundteam2026.aroundapp.ui.quest.currentLocale
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** The [SlotFormats] for the phone's locale and clock setting, in [zone], kept while they hold. */
@Composable
internal fun rememberSlotFormats(zone: ZoneId): SlotFormats {
  val locale = currentLocale()
  val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
  return remember(locale, is24Hour, zone) { SlotFormats(locale, is24Hour, zone) }
}

/**
 * The day and time formats of a slot, for the phone's [locale] and clock setting, in [zone]. Only
 * the chat uses them, for its days and message times.
 */
internal class SlotFormats(locale: Locale, is24Hour: Boolean, zone: ZoneId) {
  /** A day, e.g. "Fri, Jan 15". */
  val day: IcuDateFormat = slotFormat(DAY_SKELETON, locale, zone)
  /** A time, on the phone's 12 or 24 hour clock. */
  val time: IcuDateFormat = slotFormat(if (is24Hour) HOURS_24 else HOURS_12, locale, zone)
}

/**
 * The format Android picks for [skeleton] in [locale], writing times in [zone]. It uses Android's
 * ICU formatter, which reads every pattern letter Android returns; java.time does not, e.g. the day
 * period of Traditional Chinese on the 12-hour clock on some Android versions.
 */
internal fun slotFormat(skeleton: String, locale: Locale, zone: ZoneId): IcuDateFormat =
    IcuDateFormat.getInstanceForSkeleton(skeleton, locale).also {
      // Through java.util first, so that java.time's "Z" becomes ICU's "UTC"
      it.timeZone = IcuTimeZone.getTimeZone(TimeZone.getTimeZone(zone).id)
    }

/** The weekday, day and month, in the order of the device's language. */
private const val DAY_SKELETON = "EEEdMMM"
/** Hours and minutes on the 24-hour clock, or the 12-hour one with AM/PM, as the phone is set. */
private const val HOURS_24 = "Hm"
private const val HOURS_12 = "hm"
