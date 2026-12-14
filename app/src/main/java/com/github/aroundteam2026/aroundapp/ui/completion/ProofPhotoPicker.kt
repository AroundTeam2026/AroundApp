// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import com.github.aroundteam2026.aroundapp.ui.rememberSettingsOpener

/**
 * The proof photo of a photo quest, as the Figma "Photo" box of `S4 · Submit proof`: "Take photo"
 * and "Choose from gallery", then the photo with "Retake".
 *
 * "Take photo" asks for the camera first, and after a refusal the box offers the phone's settings.
 * A taken or picked photo goes as it is to [onPhotoChosen], which shrinks it and owns it from then
 * on, and a photo that can't be shown is dropped through [onRetake]. [ProofPhotoPickerState] makes
 * those decisions; this only wires the launchers to it.
 *
 * @param venueName The venue the proof is for, named in the box's text.
 * @param photo The picked photo, shrunk, or null while there is none.
 * @param onPhotoChosen Receives a taken or picked photo, before it is shrunk: the camera's
 *   original, or the gallery's photo.
 * @param onRetake Clears [photo], so the explorer can take or pick another one.
 * @param photos Makes the camera's files, and previews and deletes the photos.
 * @param enabled False while a photo is prepared or the form is locked, which locks the box.
 * @param questTitle The quest the photo is for, said when the photo is opened full screen.
 * @param error Why [onPhotoChosen] couldn't use the last photo, or null; the picker's own errors
 *   come first.
 * @param onClearError Clears [error], as the explorer takes or picks another photo.
 */
@Composable
fun ProofPhotoPicker(
    venueName: String,
    photo: Uri?,
    onPhotoChosen: (Uri) -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
    photos: PhotoFiles = rememberPhotoFiles(),
    enabled: Boolean = true,
    questTitle: String = "",
    error: ProofPhotoError? = null,
    onClearError: () -> Unit = {},
) {
  val context = LocalContext.current
  val settings = rememberSettingsOpener()
  val state = rememberProofPhotoPickerState(photos)
  val camera =
      rememberLauncherForActivityResult(TakePicture()) { taken ->
        state.onCameraResult(taken, onPhotoChosen)
      }
  val gallery =
      rememberLauncherForActivityResult(PickVisualMedia()) { picked -> picked?.let(onPhotoChosen) }
  val openCamera = {
    try {
      camera.launch(state.newCameraTarget())
    } catch (_: ActivityNotFoundException) {
      state.noCamera()
    }
  }
  val askForCamera =
      rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) openCamera() else state.refuseCamera()
      }
  // Back from the phone's settings, a camera allowed there brings "Take photo" back
  LifecycleResumeEffect(Unit) {
    state.onResumed(cameraAllowed(context))
    onPauseOrDispose {}
  }
  val currentOnRetake by rememberUpdatedState(onRetake)
  val preview by
      produceState<ImageBitmap?>(null, photo) { value = state.preview(photo) { currentOnRetake() } }

  ProofPhotoBox(
      venueName = venueName,
      picked = photo != null,
      preview = preview,
      cameraRefused = state.cameraRefused,
      error = state.error ?: error,
      enabled = enabled,
      questTitle = questTitle,
      onTakePhoto = {
        state.clearError()
        onClearError()
        if (cameraAllowed(context)) openCamera()
        else askForCamera.launch(Manifest.permission.CAMERA)
      },
      onChooseFromGallery = {
        state.clearError()
        onClearError()
        gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
      },
      onOpenSettings = {
        try {
          settings.openAppDetails()
        } catch (_: ActivityNotFoundException) {
          // As for a missing camera app, the gallery stays the way out
          state.noSettings()
        }
      },
      onRetake = {
        state.retake(photo)
        onRetake()
      },
      modifier = modifier,
  )
}

/** A [PhotoFiles] for the app's context, kept across recompositions. */
@Composable
private fun rememberPhotoFiles(): PhotoFiles {
  val context = LocalContext.current.applicationContext
  return remember(context) { PhotoFiles(context) }
}

private fun cameraAllowed(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
