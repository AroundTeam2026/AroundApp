// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import com.github.aroundteam2026.aroundapp.model.photo.testImage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The picker's decisions through [ProofPhotoPickerState], without the composable. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProofPhotoPickerStateTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val scope = CoroutineScope(Dispatchers.Unconfined)
  // Camera targets as plain files, so a test can write the "taken" photo into them
  private val photos = PhotoFiles(app, Dispatchers.Unconfined, share = Uri::fromFile)
  private val state = ProofPhotoPickerState(photos, scope)
  private val chosen = mutableListOf<Uri>()

  private fun Uri.file() = File(path!!)

  // The ViewModel shrinks it and deletes the original: it would be lost here on a rotation (#910)
  @Test
  fun aTakenPhotoIsHandedOverAsTheCamerasOriginal() {
    val target = state.newCameraTarget()
    testImage(app, 80, 60).file().copyTo(target.file(), overwrite = true)

    state.onCameraResult(taken = true) { chosen += it }

    assertEquals(listOf(target), chosen)
    assertTrue(target.file().exists())
  }

  @Test
  fun cancellingTheCameraDeletesItsEmptyFile() {
    val target = state.newCameraTarget().file().apply { writeText("") }

    state.onCameraResult(taken = false) { chosen += it }

    assertFalse(target.exists())
    assertEquals(emptyList<Uri>(), chosen)
  }

  @Test
  fun noCameraAppDeletesTheTargetAndSaysSo() {
    val target = state.newCameraTarget().file().apply { writeText("") }

    state.noCamera()

    assertFalse(target.exists())
    assertEquals(ProofPhotoError.NO_CAMERA, state.error)
  }

  // The camera app can make the system recreate the activity while it's open
  @Test
  fun theCameraTargetAndErrorSurviveRecreation() {
    val saver = ProofPhotoPickerState.saver(photos, scope)
    val target = state.newCameraTarget()
    testImage(app, 80, 60).file().copyTo(target.file(), overwrite = true)
    state.refuseCamera()
    state.noSettings()

    val saved = with(saver) { SaverScope { true }.save(state) }!!
    val restored = saver.restore(saved)!!

    assertTrue(restored.cameraRefused)
    assertEquals(ProofPhotoError.NO_SETTINGS, restored.error)
    restored.onCameraResult(taken = true) { chosen += it }
    assertEquals(1, chosen.size)
  }

  @Test
  fun aRefusedCameraComesBackOnlyOnceAllowed() {
    state.refuseCamera()

    state.onResumed(allowed = false)
    assertTrue(state.cameraRefused)
    state.onResumed(allowed = true)
    assertFalse(state.cameraRefused)
  }

  @Test
  fun aCopyThatCantBeShownIsDeletedAndDropped() {
    val broken = File(File(app.filesDir, "proofs").apply { mkdirs() }, "proof-broken.jpg")
    broken.writeText("not a photo")
    var dropped = 0

    val preview = runBlocking { state.preview(Uri.fromFile(broken)) { dropped++ } }

    assertNull(preview)
    assertEquals(1, dropped)
    assertFalse(broken.exists())
    assertEquals(ProofPhotoError.UNREADABLE, state.error)
  }

  @Test
  fun retakingDeletesTheCopyAndClearErrorClearsTheError() {
    val copy = File(File(app.filesDir, "proofs").apply { mkdirs() }, "proof-old.jpg")
    copy.writeText("photo")
    state.noSettings()

    state.retake(Uri.fromFile(copy))
    state.clearError()

    assertFalse(copy.exists())
    assertNull(state.error)
  }
}
