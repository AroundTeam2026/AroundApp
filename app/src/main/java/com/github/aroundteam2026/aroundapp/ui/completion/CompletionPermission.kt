// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.github.aroundteam2026.aroundapp.model.location.LocationPermissions
import com.github.aroundteam2026.aroundapp.ui.rememberSettingsOpener

/** Requests fine and coarse together; only a fine grant can continue a completion submission. */
@Composable
internal fun rememberCompletionPermission(onSubmit: () -> Unit): CompletionPermission {
  val context = LocalContext.current
  val settings = rememberSettingsOpener()
  val activity = LocalActivity.current
  val locationManager = remember(context) { context.getSystemService(LocationManager::class.java) }
  var servicesEnabled by remember { mutableStateOf(locationManager.isLocationEnabled) }
  val currentSubmit by rememberUpdatedState(onSubmit)
  var refused by rememberSaveable { mutableStateOf(false) }
  var requested by rememberSaveable { mutableStateOf(false) }
  val fineGranted = {
    ContextCompat.checkSelfPermission(context, ACCESS_FINE_LOCATION) == PERMISSION_GRANTED
  }
  val continueWithLocation = {
    // Read again at the tap: services can change while this screen is open.
    servicesEnabled = locationManager.isLocationEnabled
    if (servicesEnabled) currentSubmit() else settings.openLocationSettings()
  }
  val launcher =
      rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        refused = !fineGranted()
        if (!refused) continueWithLocation()
      }
  LifecycleResumeEffect(Unit) {
    servicesEnabled = locationManager.isLocationEnabled
    if (fineGranted()) refused = false
    onPauseOrDispose {}
  }
  return CompletionPermission(
      refused = refused,
      servicesEnabled = servicesEnabled,
      submit = {
        if (fineGranted()) continueWithLocation()
        else {
          requested = true
          launcher.launch(LocationPermissions.ALL)
        }
      },
      request = {
        servicesEnabled = locationManager.isLocationEnabled
        when {
          !servicesEnabled -> settings.openLocationSettings()
          fineGranted() -> currentSubmit()
          refused &&
              requested &&
              (activity == null ||
                  !ActivityCompat.shouldShowRequestPermissionRationale(
                      activity,
                      ACCESS_FINE_LOCATION,
                  )) ->
              // Only use settings once Android will no longer show its permission dialog.
              settings.openAppDetails()
          else -> {
            requested = true
            launcher.launch(LocationPermissions.ALL)
          }
        }
      },
  )
}

/**
 * The precise location a proof needs, as [rememberCompletionPermission] gives it.
 *
 * @property refused Whether the explorer refused precise location when last asked.
 * @property servicesEnabled Whether the phone's location is on, as last checked.
 * @property submit Submits the proof once precise location is granted and on: asks for it first, or
 *   opens the location settings while it is off.
 * @property request Fixes what blocks the location: opens the location settings while it is off,
 *   the app's settings once Android no longer shows its dialog, or else asks again.
 */
internal data class CompletionPermission(
    val refused: Boolean,
    val servicesEnabled: Boolean,
    val submit: () -> Unit,
    val request: () -> Unit,
)
