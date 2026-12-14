// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What [ProofPhotoPicker] decides about its photos, so each flow is tested without the composable:
 * the camera's target file, a refused camera, the camera's and settings' failures as [error], and
 * deleting the files that are ours. Shrinking a photo isn't its job: it would be lost with [scope]
 * when the phone rotates (#910), so the screen's ViewModel does it.
 *
 * @param photos Makes the camera's files, previews and deletes the photos.
 * @param scope Runs the deletes; the picker's.
 */
@Stable
internal class ProofPhotoPickerState(
    private val photos: PhotoFiles,
    private val scope: CoroutineScope,
    cameraRefused: Boolean = false,
    error: ProofPhotoError? = null,
    cameraTarget: Uri? = null,
) {
  /** Whether the camera permission was refused, so the box offers the phone's settings. */
  var cameraRefused by mutableStateOf(cameraRefused)
    private set

  /** Why the camera, the settings or the photo's preview failed, or null. */
  var error by mutableStateOf(error)
    private set

  /**
   * The file the camera app writes into while it's open, kept in case the activity is recreated.
   */
  private var cameraTarget: Uri? = cameraTarget

  /** A new file for the camera app to write into, kept until [onCameraResult]. */
  fun newCameraTarget(): Uri = photos.newCameraTarget().also { cameraTarget = it }

  /**
   * The camera app closed: gives its photo to [onPhotoChosen] if one was [taken], or else deletes
   * the empty file.
   */
  fun onCameraResult(taken: Boolean, onPhotoChosen: (Uri) -> Unit) {
    val target = cameraTarget ?: return
    cameraTarget = null
    if (taken) onPhotoChosen(target) else scope.launch { photos.discard(target) }
  }

  /** No app could take the photo: deletes the empty file, and says so. */
  fun noCamera() {
    cameraTarget?.let { scope.launch { photos.discard(it) } }
    cameraTarget = null
    error = ProofPhotoError.NO_CAMERA
  }

  /** The camera permission was refused. */
  fun refuseCamera() {
    cameraRefused = true
  }

  /** Back on screen: a camera [allowed] meanwhile, e.g. in the phone's settings, brings it back. */
  fun onResumed(allowed: Boolean) {
    if (allowed) cameraRefused = false
  }

  /** The phone has no screen for the app's settings. */
  fun noSettings() {
    error = ProofPhotoError.NO_SETTINGS
  }

  /** Clears [error], before the explorer tries again. */
  fun clearError() {
    error = null
  }

  /** Deletes [photo], the copy the explorer is about to retake. */
  fun retake(photo: Uri?) {
    photo?.let { scope.launch { photos.discard(it) } }
  }

  /**
   * [photo]'s preview, or null if there is none. A copy that can't even be shown isn't sent: it's
   * deleted, [error] says why, and [onUnreadable] drops it.
   */
  suspend fun preview(photo: Uri?, onUnreadable: () -> Unit): ImageBitmap? =
      try {
        photo?.let { photos.preview(it).asImageBitmap() }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        photo?.let { photos.discard(it) }
        error = ProofPhotoError.UNREADABLE
        onUnreadable()
        null
      }

  companion object {
    /**
     * Keeps what the explorer would lose if the activity were recreated, e.g. by the camera app.
     */
    fun saver(photos: PhotoFiles, scope: CoroutineScope): Saver<ProofPhotoPickerState, Any> =
        listSaver(
            save = { listOf(it.cameraRefused, it.error?.name, it.cameraTarget?.toString()) },
            restore = {
              ProofPhotoPickerState(
                  photos,
                  scope,
                  cameraRefused = it[0] as Boolean,
                  error = (it[1] as String?)?.let(ProofPhotoError::valueOf),
                  cameraTarget = (it[2] as String?)?.toUri(),
              )
            },
        )
  }
}

/** A [ProofPhotoPickerState] for [photos], saved across recreation. */
@Composable
internal fun rememberProofPhotoPickerState(photos: PhotoFiles): ProofPhotoPickerState {
  val scope = rememberCoroutineScope()
  return rememberSaveable(photos, saver = ProofPhotoPickerState.saver(photos, scope)) {
    ProofPhotoPickerState(photos, scope)
  }
}
