// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp

import android.content.ComponentName
import android.content.Context
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** How the app's window makes room for the keyboard. */
@RunWith(AndroidJUnit4::class)
class KeyboardResizeTest {
  // Each screen makes room for the keyboard itself. Panning would also slide the whole screen up,
  // the back button under the status bar (#917)
  @Test
  fun theAppResizesForTheKeyboardRatherThanPanning() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val activity =
        context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

    assertEquals(SOFT_INPUT_ADJUST_RESIZE, activity.softInputMode and SOFT_INPUT_MASK_ADJUST)
  }
}
