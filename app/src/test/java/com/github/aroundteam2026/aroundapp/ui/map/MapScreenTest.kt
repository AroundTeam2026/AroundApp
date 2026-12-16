// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.rewardExpiringAt
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel.Companion.NEARBY_RADIUS_METERS
import com.github.aroundteam2026.aroundapp.ui.navigation.AroundApp
import com.github.aroundteam2026.aroundapp.ui.navigation.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class MapScreenTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val zurich = Location(47.3769, 8.5417)
  private val repository = FakeLocationRepository(zurich)
  private val viewModel =
      MapViewModel(
          repository,
          FakeQuestRepository(),
          FakeVenueRepository(),
          FakeConnectivityRepository(),
      )
  private val state
    get() = viewModel.uiState.value

  /** Shows the screen of [model]; the permission dialog, if asked for, answers with [answer]. */
  private fun show(
      answer: Map<String, Boolean>? = null,
      model: MapViewModel = viewModel,
  ): PermissionDialog {
    val dialog = PermissionDialog(answer)
    composeTestRule.setContent {
      WithAppContainer() {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
          MapScreen(model, onFocusQuest = { _, _ -> }, onOpenQuest = { _, _ -> })
        }
      }
    }
    composeTestRule.waitForIdle()
    return dialog
  }

  @Test
  fun asksForPreciseAndApproximateLocationTogether() {
    val dialog = show()

    assertEquals(1, dialog.requests.size)
    assertEquals(
        setOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION),
        dialog.requests.single().toSet(),
    )
  }

  @Test
  fun anAlreadyGrantedPermissionLocatesWithoutAsking() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)

    val dialog = show()

    assertTrue(dialog.requests.isEmpty())
    assertEquals(1, repository.calls)
    assertTrue(state.showsUserLocation)
  }

  @Test
  fun anApproximateLocationIsEnoughToLocate() {
    val dialog = show(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to true))

    assertEquals(1, dialog.requests.size)
    assertEquals(1, repository.calls)
    assertTrue(state.showsUserLocation)
  }

  @Test
  fun aRefusalKeepsLausanneAndNeverLocates() {
    val dialog = show(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))

    assertEquals(1, dialog.requests.size)
    assertEquals(0, repository.calls)
    assertFalse(state.showsUserLocation)
    assertEquals(DEFAULT_MAP_CENTER.boundsWithin(NEARBY_RADIUS_METERS), state.areaToFrame)
  }

  /** Shows the app with this test's map on the Map tab, then opens it. */
  private fun showInApp(answer: Map<String, Boolean>): PermissionDialog {
    val dialog = PermissionDialog(answer)
    composeTestRule.setContent {
      WithAppContainer() {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
          AroundApp(
              explorerUid = "explorer",
              onSignOut = {},
              screen = { tab ->
                if (tab == Tab.MAP)
                    MapScreen(viewModel, onFocusQuest = { _, _ -> }, onOpenQuest = { _, _ -> })
                else Text(tab.route)
              },
          )
        }
      }
    }
    openTab(Tab.MAP)
    return dialog
  }

  private fun openTab(tab: Tab) {
    composeTestRule.onNodeWithTag(tab.tabTag).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun aRefusalIsNotAskedAgainWhenComingBackToTheMap() {
    val dialog = showInApp(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))

    openTab(Tab.PROFILE)
    openTab(Tab.MAP)

    assertEquals(1, dialog.requests.size)
    assertFalse(state.showsUserLocation)
  }

  // The permission is checked before the earlier refusal, so a later grant always counts
  @Test
  fun aPermissionGrantedInTheSettingsIsUsedOnReturn() {
    showInApp(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))
    openTab(Tab.PROFILE)

    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_COARSE_LOCATION)
    openTab(Tab.MAP)

    assertEquals(1, repository.calls)
    assertTrue(state.showsUserLocation)
  }

  /** Leaves the app and comes back, as when the user visits Android's settings. */
  private fun leaveAndReturnToTheApp() {
    composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    composeTestRule.waitForIdle()
  }

  @Test
  fun aPermissionGrantedInTheSettingsIsUsedWhenTheAppResumes() {
    // Coming back from the settings resumes the app without leaving the map. Shown in the app,
    // where the Map tab's navigation entry, not the activity, is what resumes the map.
    val dialog = showInApp(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))
    assertFalse(state.showsUserLocation)

    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(ACCESS_COARSE_LOCATION)
    leaveAndReturnToTheApp()

    assertEquals(1, repository.calls)
    assertTrue(state.showsUserLocation)
    assertEquals(1, dialog.requests.size)
  }

  // Android's own permission dialog pauses and resumes the app, so asking on resume would loop
  @Test
  fun resumingAfterARefusalDoesNotAskAgain() {
    val dialog = show(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))

    leaveAndReturnToTheApp()

    assertEquals(1, dialog.requests.size)
    assertFalse(state.showsUserLocation)
    assertEquals(0, repository.calls)
  }

  @Test
  fun aRewardThatExpiredWhileThePhoneSleptIsDroppedWhenTheAppResumes() {
    // Robolectric's main looper doesn't run a delay until its own clock advances, so moving this
    // clock alone is the phone waking from deep sleep after the reward ended
    var now = 0L
    val quest = testQuest(reward = rewardExpiringAt(60_000))
    val model =
        MapViewModel(
            repository,
            FakeQuestRepository(initialQuests = listOf(quest)),
            FakeVenueRepository(listOf(testVenue())),
            FakeConnectivityRepository(),
            clock = { now },
        )
    show(model = model)
    assertEquals(listOf(quest.id), model.uiState.value.nearby.map { it.questId })

    now = 120_000
    leaveAndReturnToTheApp()

    assertEquals(emptyList<NearbyQuest>(), model.uiState.value.nearby)
  }

  @Test
  fun backEndsTheVisitSoTheNextVisitAsksAgain() {
    // Back pops the map with its state, unlike switching tabs
    val dialog = showInApp(mapOf(ACCESS_FINE_LOCATION to false, ACCESS_COARSE_LOCATION to false))

    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.waitForIdle()
    openTab(Tab.MAP)

    assertEquals(2, dialog.requests.size)
  }

  @Test
  fun aDismissedDialogCountsAsARefusal() {
    // Android answers with no grants at all when the dialog is dismissed, e.g. on rotation
    val dialog = show(emptyMap())

    assertEquals(1, dialog.requests.size)
    assertEquals(0, repository.calls)
    assertFalse(state.showsUserLocation)
  }
}

/**
 * Stands in for the system permission dialog: records requests and answers with [answer], which a
 * test may change between requests.
 */
internal class PermissionDialog(var answer: Map<String, Boolean>?) : ActivityResultRegistryOwner {
  val requests = mutableListOf<Array<String>>()

  override val activityResultRegistry =
      object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
          @Suppress("UNCHECKED_CAST")
          requests += input as Array<String>
          answer?.let { dispatchResult(requestCode, it) }
        }
      }
}
