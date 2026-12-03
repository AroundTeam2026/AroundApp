// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.notification

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.failingPrefsContext
import com.github.aroundteam2026.aroundapp.model.prefsFile
import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationPromptStoreSharedPrefsTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  /** The preferences file itself: what the next launch reads. */
  private val file = prefsFile(context, NotificationPromptStoreSharedPrefs.PREFS_NAME)

  private fun TestScope.store() =
      NotificationPromptStoreSharedPrefs(context, StandardTestDispatcher(testScheduler))

  @Test fun aNewPhoneHasNotAnswered() = runTest { assertFalse(store().wasAnswered()) }

  @Test
  fun anAnswerIsOnDiskWhenItReturns_andTheNextLaunchReadsIt() = runTest {
    store().markAnswered()

    assertTrue(file.readText().contains("answered"))
    assertTrue(store().wasAnswered())
  }

  @Test(expected = IOException::class)
  fun aFailedWriteIsReported() = runTest {
    NotificationPromptStoreSharedPrefs(failingPrefsContext(), StandardTestDispatcher(testScheduler))
        .markAnswered()
  }
}
