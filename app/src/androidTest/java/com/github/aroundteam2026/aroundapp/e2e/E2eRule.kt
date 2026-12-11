// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.os.Build
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.rule.GrantPermissionRule
import com.github.aroundteam2026.aroundapp.MainActivity
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.testing.FirebaseEmulator
import com.github.aroundteam2026.aroundapp.testing.clearFirestore
import com.google.firebase.Firebase
import com.google.firebase.app
import com.google.firebase.auth.auth
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Starts the app signed out against the Firebase emulators, on an empty Firestore, for end-to-end
 * tests. Use it as the test's only rule and drive the app through [composeTestRule].
 *
 * `createAndroidComposeRule<MainActivity>()` launches the activity before `@Before` runs, so
 * connecting to the emulators there would be too late: the app would already use the real Firebase
 * project. This rule connects, clears the app's project on the Firestore emulator and signs out
 * first, grants the location permission (otherwise the map's permission dialog covers the app) and,
 * on Android 13 and later, the notification one (otherwise the explanation before its dialog covers
 * home after sign-in), and only then launches [MainActivity].
 *
 * @param connection The connection a test takes the app offline with: the app's screens follow it
 *   instead of Android's, and the device is back online after the test, so the next one doesn't
 *   start offline. Null for a test that stays online, on the device's own connection.
 */
class E2eRule(private val connection: DeviceConnection? = null) : TestRule {
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  override fun apply(base: Statement, description: Description): Statement =
      RuleChain.outerRule(
              object : ExternalResource() {
                override fun before() {
                  FirebaseEmulator.connect()
                  // What earlier runs saved, such as quests where a test seeds its own, would
                  // change what the app shows
                  clearFirestore(Firebase.app.options.projectId!!)
                  Firebase.auth.signOut()
                  ConnectivityRepositoryProvider.override = connection?.connectivity
                }

                override fun after() {
                  connection?.goOnline()
                  ConnectivityRepositoryProvider.override = null
                }
              }
          )
          .around(GrantPermissionRule.grant(*PERMISSIONS))
          .around(composeTestRule)
          .apply(base, description)
}

/** What [E2eRule] grants: POST_NOTIFICATIONS only exists from Android 13. */
private val PERMISSIONS =
    listOfNotNull(
            ACCESS_FINE_LOCATION,
            ACCESS_COARSE_LOCATION,
            POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU },
        )
        .toTypedArray()
