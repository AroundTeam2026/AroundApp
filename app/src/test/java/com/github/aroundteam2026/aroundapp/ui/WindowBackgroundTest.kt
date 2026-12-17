// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import android.app.Application
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The window shows through until Compose draws its first frame, so it has the app's background too,
 * not the white of Material Components' DayNight theme (#1043).
 */
@RunWith(AndroidJUnit4::class)
class WindowBackgroundTest {
  private fun windowBackground(): String {
    val context =
        ContextThemeWrapper(
            ApplicationProvider.getApplicationContext<Application>(),
            R.style.Theme_AroundApp,
        )
    val value = TypedValue()
    context.theme.resolveAttribute(android.R.attr.windowBackground, value, true)
    return "#%08X".format(value.data)
  }

  @Test
  fun theWindowIsCreamInLightMode() {
    assertEquals("#%08X".format(AroundColors.Cream.toArgb()), windowBackground())
  }

  @Test
  @Config(qualifiers = "night")
  fun theWindowIsInkInDarkMode() {
    assertEquals("#%08X".format(AroundColors.Ink.toArgb()), windowBackground())
  }
}
