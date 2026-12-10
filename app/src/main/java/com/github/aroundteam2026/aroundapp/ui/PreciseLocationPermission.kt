// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui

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

/**
 * Asks for precise location before [onGranted], which needs it: fine and coarse together, as only a
 * fine grant lets [onGranted] run. Used by the completion screen and the "Meet explorers" card.
 */
@Composable
internal fun rememberPreciseLocationPermission(onGranted: () -> Unit): PreciseLocationPermission {
  val context = LocalContext.current
  val settings = rememberSettingsOpener()
  val activity = LocalActivity.current
  val locationManager = remember(context) { context.getSystemService(LocationManager::class.java) }
  var servicesEnabled by remember { mutableStateOf(locationManager.isLocationEnabled) }
  val currentOnGranted by rememberUpdatedState(onGranted)
  var refused by rememberSaveable { mutableStateOf(false) }
  var requested by rememberSaveable { mutableStateOf(false) }
  val fineGranted = {
    ContextCompat.checkSelfPermission(context, ACCESS_FINE_LOCATION) == PERMISSION_GRANTED
  }
  val continueWithLocation = {
    // Read again at the tap: services can change while this screen is open.
    servicesEnabled = locationManager.isLocationEnabled
    if (servicesEnabled) currentOnGranted() else settings.openLocationSettings()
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
  return PreciseLocationPermission(
      refused = refused,
      servicesEnabled = servicesEnabled,
      proceed = {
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
          fineGranted() -> currentOnGranted()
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
 * @property refused Whether the explorer refused precise location; cleared once it is granted, also
 *   later in Settings.
 * @property servicesEnabled Whether the phone's location is on.
 * @property proceed Runs the action, after asking for precise location when it is missing, or opens
 *   the location settings when location is off.
 * @property request Recovers precise location: opens the location settings when location is off,
 *   asks again while Android still shows its dialog, then opens the app's settings.
 */
internal data class PreciseLocationPermission(
    val refused: Boolean,
    val servicesEnabled: Boolean,
    val proceed: () -> Unit,
    val request: () -> Unit,
)
