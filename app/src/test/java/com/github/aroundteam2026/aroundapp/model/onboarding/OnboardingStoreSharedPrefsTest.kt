// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.failingPrefsContext
import com.github.aroundteam2026.aroundapp.model.prefsFile
import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingStoreSharedPrefsTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  /** The preferences file itself: what the next launch reads. */
  private val file = prefsFile(context, OnboardingStoreSharedPrefs.PREFS_NAME)

  private fun TestScope.store() =
      OnboardingStoreSharedPrefs(context, StandardTestDispatcher(testScheduler))

  @Test fun aNewExplorerHasNotSeenThePages() = runTest { assertFalse(store().wasSeen(ALICE)) }

  @Test
  fun whatWasSeenIsOnDiskWhenItReturns_andIsReadBack() = runTest {
    store().markSeen(ALICE)

    assertTrue(file.readText().contains("seen_$ALICE"))
    assertTrue(store().wasSeen(ALICE))
  }

  @Test
  fun itIsKeptPerExplorer() = runTest {
    store().markSeen(ALICE)

    assertFalse(store().wasSeen(BOB))
  }

  @Test
  fun aFinishedTutorialIsKeptWithItsVersion_perAccountAndTutorial() = runTest {
    store().markDone(ALICE, "first-quest", version = 1)
    store().markDone(ALICE, "first-quest", version = 2)

    assertEquals(2, store().doneVersion(ALICE, "first-quest"))
    assertNull(store().doneVersion(ALICE, "another"))
    assertNull(store().doneVersion(BOB, "first-quest"))
  }

  /** The file as v0.1.6 left it: nobody sees the pages again after the update. */
  @Test
  fun whoSawThePagesBeforeTheUpdateHasStillSeenThem_withNoTutorialDone() = runTest {
    context
        .getSharedPreferences("onboarding", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("seen_$ALICE", true)
        .commit()

    assertTrue(store().wasSeen(ALICE))
    assertNull(store().doneVersion(ALICE, "first-quest"))
  }

  @Test(expected = IOException::class)
  fun aFailedWriteOfAFinishedTutorialIsReported() = runTest {
    OnboardingStoreSharedPrefs(failingPrefsContext(), StandardTestDispatcher(testScheduler))
        .markDone(ALICE, "first-quest", version = 1)
  }

  @Test(expected = IOException::class)
  fun aFailedWriteIsReported() = runTest {
    OnboardingStoreSharedPrefs(failingPrefsContext(), StandardTestDispatcher(testScheduler))
        .markSeen(ALICE)
  }
}
