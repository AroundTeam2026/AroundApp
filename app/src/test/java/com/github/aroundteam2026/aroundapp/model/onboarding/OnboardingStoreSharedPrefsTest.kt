// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingStoreSharedPrefsTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  /** The preferences file itself: what the next launch reads. */
  private val file =
      File(context.dataDir, "shared_prefs/${OnboardingStoreSharedPrefs.PREFS_NAME}.xml")

  private fun TestScope.store() =
      OnboardingStoreSharedPrefs(context, StandardTestDispatcher(testScheduler))

  @Test fun aNewExplorerHasNotSeenThePages() = runTest { assertFalse(store().wasSeen("alice")) }

  @Test
  fun whatWasSeenIsOnDiskWhenItReturns_andTheNextLaunchReadsIt() = runTest {
    store().markSeen("alice")

    assertTrue(file.readText().contains("seen_alice"))
    assertTrue(store().wasSeen("alice"))
  }

  @Test
  fun itIsKeptPerExplorer() = runTest {
    store().markSeen("alice")

    assertFalse(store().wasSeen("bob"))
  }

  @Test(expected = IOException::class)
  fun aFailedWriteIsReported() = runTest {
    val editor = mockk<SharedPreferences.Editor>()
    every { editor.putBoolean(any(), any()) } returns editor
    every { editor.commit() } returns false
    val failing = mockk<Context>()
    every { failing.getSharedPreferences(any(), any()) } returns
        mockk { every { edit() } returns editor }

    OnboardingStoreSharedPrefs(failing, StandardTestDispatcher(testScheduler)).markSeen("alice")
  }
}
