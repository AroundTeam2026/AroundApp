// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Opening Android's settings once per visit, whatever the screen asks for. */
@RunWith(RobolectricTestRunner::class)
class SettingsOpenerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** The settings screens the phone was asked to open. */
  private val opened = mutableListOf<Intent>()

  /** A phone that records what it opens, and has no screen for the actions in [missing]. */
  private fun phone(vararg missing: String) =
      object : ContextWrapper(compose.activity) {
        override fun startActivity(intent: Intent) {
          if (intent.action in missing) throw ActivityNotFoundException(intent.action)
          opened += intent
        }
      }

  @Test
  fun aSecondCallWhileTheSettingsAreOpenDoesNothing() {
    val settings = SettingsOpener(phone())

    settings.openLocationSettings()
    settings.openAppDetails()

    assertEquals(listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS), opened.map { it.action })
  }

  @Test
  fun backOnTheScreenTheSettingsOpenAgain() {
    lateinit var settings: SettingsOpener
    compose.setContent { settings = rememberSettingsOpener() }
    compose.runOnIdle { settings.openLocationSettings() }

    compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    compose.runOnIdle { settings.openAppDetails() }

    // Robolectric hands back the latest screen first
    val app = shadowOf(compose.activity)
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app.nextStartedActivity.action)
    assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, app.nextStartedActivity.action)
  }

  @Test
  fun theAppDetailsAreAroundsOwnPage() {
    val phone = phone()

    SettingsOpener(phone).openAppDetails()

    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.single().action)
    assertEquals(Uri.fromParts("package", phone.packageName, null), opened.single().data)
  }

  @Test
  fun aScreenThePhoneLacksOpensNothingAndTheNextCallTriesAgain() {
    val settings = SettingsOpener(phone(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

    assertThrows(ActivityNotFoundException::class.java) { settings.openLocationSettings() }
    settings.openAppDetails()

    assertEquals(listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS), opened.map { it.action })
  }

  @Test
  fun aPhoneWithoutEitherNotificationScreenSaysSo() {
    val settings =
        SettingsOpener(
            phone(
                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            )
        )

    assertThrows(ActivityNotFoundException::class.java) { settings.openNotificationSettings() }
    assertEquals(emptyList<Intent>(), opened)
  }
}
