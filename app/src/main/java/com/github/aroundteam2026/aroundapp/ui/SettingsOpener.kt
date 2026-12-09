// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Opens Android's settings screens, one at a time: once one is open, later calls do nothing until
 * the screen that opened it is back in front. Without it, the second tap of a fast double tap opens
 * a second copy on top of the first, and the user has to press Back twice.
 * `Intent.FLAG_ACTIVITY_SINGLE_TOP` can't prevent it: it only applies when the same activity is
 * already on top of the same task, which each phone's Settings app decides, so the guard is here.
 *
 * Get one with [rememberSettingsOpener].
 */
class SettingsOpener internal constructor(private val context: Context) {
  /** Whether a settings screen this opened may still be in front of the app. */
  internal var opened = false

  /**
   * Opens [intent], unless a settings screen this opened is still in front.
   *
   * @throws ActivityNotFoundException if the phone has no screen for [intent]. Nothing opens, so
   *   the next call tries again.
   */
  fun open(intent: Intent) {
    if (opened) return
    context.startActivity(intent)
    opened = true
  }

  /**
   * Opens Around's page in Android's app settings, where its permissions are.
   *
   * @throws ActivityNotFoundException if the phone has no such page.
   */
  fun openAppDetails() =
      open(
          Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.fromParts("package", context.packageName, null),
          )
      )

  /**
   * Opens Android's location settings, where location can be turned on.
   *
   * @throws ActivityNotFoundException if the phone has no such screen.
   */
  fun openLocationSettings() = open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

  /**
   * Opens Android's notification settings for Around, or, on a phone without that screen, Around's
   * page in the app settings, which links to them.
   *
   * @throws ActivityNotFoundException if the phone has neither.
   */
  fun openNotificationSettings() {
    try {
      open(
          Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
              .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      )
    } catch (_: ActivityNotFoundException) {
      openAppDetails()
    }
  }
}

/** A [SettingsOpener] for this screen, ready again each time the screen is back in front. */
@Composable
fun rememberSettingsOpener(): SettingsOpener {
  val context = LocalContext.current
  val opener = remember(context) { SettingsOpener(context) }
  LifecycleResumeEffect(opener) {
    opener.opened = false
    onPauseOrDispose {}
  }
  return opener
}
