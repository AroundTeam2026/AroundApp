// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The "Meet explorers" card asking for precise location before showing the explorer. */
@RunWith(RobolectricTestRunner::class)
class MeetExplorersCardPermissionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val model =
      VisibilityViewModel(
          VISIBILITY_TEST_UID,
          FakePresenceRepository(),
          FakeLocationRepository(VISIBILITY_TEST_LOCATION),
          FakeConnectivityRepository(),
      )

  /** Whether Android's permission dialog grants precise location. */
  private var grantsFine = false
  private var permissionRequests = 0

  private val oneHour = C.Tag.VISIBILITY_PRESET_PREFIX + VisibilityPreset.ONE_HOUR.name

  @Before
  fun showCard() {
    shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
    shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION)
    shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
    val results =
        object : ActivityResultRegistryOwner {
          override val activityResultRegistry =
              object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                  permissionRequests++
                  if (grantsFine) shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
                  dispatchResult(
                      requestCode,
                      mapOf(ACCESS_FINE_LOCATION to grantsFine, ACCESS_COARSE_LOCATION to true),
                  )
                }
              }
        }
    compose.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides results) {
        AroundAppTheme { MeetExplorersCard(model) }
      }
    }
    waitFor(oneHour)
  }

  private fun waitFor(tag: String) =
      compose.waitUntil(WAIT_MS) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
      }

  /** Leaves the app and comes back, as after the explorer visits Android's settings. */
  private fun leaveAndComeBack(whileAway: () -> Unit) {
    compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    whileAway()
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
  }

  @Test
  fun aChoiceAsksForPreciseLocationThenShowsTheExplorerOnceGranted() {
    grantsFine = true

    compose.onNodeWithTag(oneHour).performClick()

    waitFor(C.Tag.VISIBILITY_HIDE)
    assertEquals(1, permissionRequests)
    compose.onNodeWithTag(C.Tag.VISIBILITY_PRECISE_REQUIRED).assertDoesNotExist()
  }

  @Test
  fun refusedTheCardSaysPreciseLocationIsNeededInPlaceOfRetry() {
    compose.onNodeWithTag(oneHour).performClick()

    compose.onNodeWithTag(C.Tag.VISIBILITY_PRECISE_REQUIRED).assertExists()
    compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).assertDoesNotExist()
    compose.runOnIdle { assertNull(model.state.value.visibleUntil) }
  }

  @Test
  fun allowAsksAgainWhileAndroidCanAndThenShowsTheRefusedChoice() {
    compose.onNodeWithTag(oneHour).performClick()
    shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION, true)
    grantsFine = true

    compose.onNodeWithTag(C.Tag.VISIBILITY_ALLOW_LOCATION).performClick()

    waitFor(C.Tag.VISIBILITY_HIDE)
    assertEquals(2, permissionRequests)
    compose.onNodeWithTag(C.Tag.VISIBILITY_PRECISE_REQUIRED).assertDoesNotExist()
  }

  @Test
  fun allowOpensTheAppSettingsOnceAndroidNoLongerAsks() {
    compose.onNodeWithTag(oneHour).performClick()

    compose.onNodeWithTag(C.Tag.VISIBILITY_ALLOW_LOCATION).performClick()

    compose.runOnIdle {
      val intent = shadowOf(app).nextStartedActivity
      assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
      assertEquals("package:${app.packageName}", intent.data.toString())
      assertEquals(1, permissionRequests)
    }
  }

  @Test
  fun grantedLaterInSettingsTheLineGoesAndAChoiceShowsWithoutAsking() {
    compose.onNodeWithTag(oneHour).performClick()

    leaveAndComeBack { shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION) }

    compose.onNodeWithTag(C.Tag.VISIBILITY_PRECISE_REQUIRED).assertDoesNotExist()
    compose.onNodeWithTag(oneHour).performClick()
    waitFor(C.Tag.VISIBILITY_HIDE)
    assertEquals(1, permissionRequests)
  }

  private companion object {
    const val WAIT_MS = 5_000L
  }
}
