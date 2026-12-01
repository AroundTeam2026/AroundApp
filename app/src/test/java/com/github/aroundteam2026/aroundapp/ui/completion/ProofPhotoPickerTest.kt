// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.EXPLORER_UID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * The picker with its permission, camera and gallery, which [FakeActivityResults] answers in place
 * of Android and the other apps. How each state is drawn is in [ProofPhotoBoxTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProofPhotoPickerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  // Plain files instead of FileProvider, which can't find the cache under Windows paths
  private val photos = proofPhotos()
  private val picked = mutableListOf<Uri>()
  private val queue = FakeProofUploadQueue()
  private var retakes = 0

  private fun proofPhotos(limitBytes: Int = Int.MAX_VALUE) =
      ProofPhotos(app, Dispatchers.Unconfined, limitBytes, share = { Uri.fromFile(it) })

  /**
   * Shows the picker with [photo]; each photo it hands over becomes the picked one. [context]
   * replaces the activity's, as when a test needs a missing settings screen.
   */
  private fun show(
      results: FakeActivityResults,
      photo: Uri? = null,
      photos: ProofPhotos = this.photos,
      context: Context? = null,
  ): FakeActivityResults {
    compose.setContent {
      if (context == null) Picker(results, photo, photos)
      else Picker(results, photo, photos, context)
    }
    compose.waitForIdle()
    return results
  }

  @Composable
  private fun Picker(
      results: FakeActivityResults,
      photo: Uri?,
      photos: ProofPhotos,
      context: Context = LocalContext.current,
  ) {
    var current by remember { mutableStateOf(photo) }
    CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides results,
        LocalContext provides context,
    ) {
      AroundAppTheme {
        ProofPhotoPicker(
            venueName = "Café Lumière",
            photo = current,
            onPhotoPicked = {
              picked += it
              current = it
            },
            onRetake = {
              retakes++
              current = null
            },
            photos = photos,
            keptPhotos = queue::keptPhotos,
        )
      }
    }
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  private fun tap(tag: String) {
    node(tag).performClick()
    compose.waitForIdle()
  }

  private fun allowCamera() = shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

  private fun leaveAndComeBack() {
    compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    compose.waitForIdle()
  }

  private fun FakeActivityResults.cameraFile() =
      File((inputsOf<TakePicture>().single() as Uri).path!!)

  private fun errorSays(@StringRes message: Int) {
    node(C.Tag.PROOF_PHOTO_ERROR).assertIsDisplayed().assertTextEquals(app.getString(message))
  }

  @Test
  fun takingAPhotoAsksForTheCameraFirst() {
    val results = show(FakeActivityResults(permission = true, camera = photo()))

    tap(C.Tag.PROOF_PHOTO_TAKE)

    assertEquals(listOf<Any?>(Manifest.permission.CAMERA), results.inputsOf<RequestPermission>())
    assertEquals(1, results.inputsOf<TakePicture>().size)
  }

  @Test
  fun aTakenPhotoIsShrunkPickedAndShownAndTheOriginalDeleted() {
    allowCamera()
    val results = show(FakeActivityResults(camera = photo()))

    tap(C.Tag.PROOF_PHOTO_TAKE)

    // An allowed camera opens without asking again
    assertTrue(results.inputsOf<RequestPermission>().isEmpty())
    assertNotEquals(results.inputsOf<TakePicture>(), picked)
    assertTrue(File(picked.single().path!!).exists())
    assertFalse(results.cameraFile().exists())
    node(C.Tag.PROOF_PHOTO_IMAGE).assertIsDisplayed()
    node(C.Tag.PROOF_PHOTO_RETAKE).assertIsDisplayed()
  }

  @Test
  fun aCancelledCameraPicksNothingAndLeavesNoFile() {
    allowCamera()
    val results = show(FakeActivityResults(camera = null))

    tap(C.Tag.PROOF_PHOTO_TAKE)

    assertTrue(picked.isEmpty())
    assertFalse(results.cameraFile().exists())
    node(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
  }

  @Test
  fun aPhotoTakenWhileTheActivityWasRecreatedIsStillPicked() {
    allowCamera()
    val results = FakeActivityResults(camera = photo(), holdCamera = true)
    val restoration = StateRestorationTester(compose)
    restoration.setContent { Picker(results, photo = null, photos = photos) }
    tap(C.Tag.PROOF_PHOTO_TAKE)

    // The camera app is still open when the activity is recreated, then returns its photo
    restoration.emulateSavedInstanceStateRestore()
    results.finishCamera()
    compose.waitForIdle()

    assertEquals(1, picked.size)
    node(C.Tag.PROOF_PHOTO_RETAKE).assertIsDisplayed()
  }

  // Leaving cancels the copy, and with it the cleanup unless that cleanup can't be cancelled
  @Test
  fun leavingWhileATakenPhotoIsShrunkStillDeletesTheOriginal() {
    allowCamera()
    val io = HeldDispatcher()
    val held = ProofPhotos(app, io, share = { Uri.fromFile(it) })
    val results = FakeActivityResults(camera = photo())
    var shown by mutableStateOf(true)
    compose.setContent { if (shown) Picker(results, photo = null, photos = held) }
    tap(C.Tag.PROOF_PHOTO_TAKE)

    shown = false
    do compose.waitForIdle() while (io.runHeld())

    assertTrue(picked.isEmpty())
    assertFalse(results.cameraFile().exists())
  }

  @Test
  fun withoutACameraAppTheBoxSaysSoAndTheGalleryStillWorks() {
    allowCamera()
    show(FakeActivityResults(noCameraApp = true, gallery = testImage(app, 80, 60)))

    tap(C.Tag.PROOF_PHOTO_TAKE)
    errorSays(R.string.proof_photo_no_camera)
    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertEquals(1, picked.size)
  }

  @Test
  fun openSettingsShowsTheAppsSettings() {
    show(FakeActivityResults(permission = false))
    tap(C.Tag.PROOF_PHOTO_TAKE)

    tap(C.Tag.PROOF_PHOTO_OPEN_SETTINGS)

    val opened = shadowOf(compose.activity).nextStartedActivity
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
    assertEquals("package:${app.packageName}", opened.dataString)
  }

  // A phone whose settings app can't show the app's page would otherwise crash here
  @Test
  fun withoutASettingsScreenTheBoxSaysSoAndTheGalleryStillWorks() {
    val noSettings =
        object : ContextWrapper(compose.activity) {
          override fun startActivity(intent: Intent?) {
            throw ActivityNotFoundException("No settings screen")
          }
        }
    show(
        FakeActivityResults(permission = false, gallery = testImage(app, 80, 60)),
        context = noSettings,
    )
    tap(C.Tag.PROOF_PHOTO_TAKE)

    tap(C.Tag.PROOF_PHOTO_OPEN_SETTINGS)
    errorSays(R.string.proof_photo_no_settings)
    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertEquals(1, picked.size)
  }

  @Test
  fun backFromTheSettingsWithTheCameraAllowedTakePhotoReturns() {
    show(FakeActivityResults(permission = false))
    tap(C.Tag.PROOF_PHOTO_TAKE)

    allowCamera()
    leaveAndComeBack()

    node(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
  }

  @Test
  fun backFromTheSettingsWithoutTheCameraTheRefusalStays() {
    show(FakeActivityResults(permission = false))
    tap(C.Tag.PROOF_PHOTO_TAKE)

    leaveAndComeBack()

    node(C.Tag.PROOF_PHOTO_OPEN_SETTINGS).assertIsDisplayed()
  }

  @Test
  fun afterARefusedCameraTheGalleryStillPicksAPhoto() {
    show(FakeActivityResults(permission = false, gallery = testImage(app, 80, 60)))
    tap(C.Tag.PROOF_PHOTO_TAKE)

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertEquals(1, picked.size)
    node(C.Tag.PROOF_PHOTO_IMAGE).assertIsDisplayed()
  }

  @Test
  fun theGalleryAsksForNoPermissionAndAShrunkCopyIsPicked() {
    val image = testImage(app, 80, 60)
    val results = show(FakeActivityResults(gallery = image))

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertTrue(results.inputsOf<RequestPermission>().isEmpty())
    assertNotEquals(image, picked.single())
    // The gallery's photo is the explorer's: it stays where it was
    assertTrue(File(image.path!!).exists())
    node(C.Tag.PROOF_PHOTO_IMAGE).assertIsDisplayed()
  }

  @Test
  fun aClosedGalleryPicksNothing() {
    show(FakeActivityResults(gallery = null))

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertTrue(picked.isEmpty())
    node(C.Tag.PROOF_PHOTO_GALLERY).assertIsDisplayed()
  }

  @Test
  fun aPhotoThatCantBeReadSaysSoAndPicksNothing() {
    val text = File(app.cacheDir, "not-a-photo.txt").apply { writeText("hello") }
    show(FakeActivityResults(gallery = Uri.fromFile(text)))

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertTrue(picked.isEmpty())
    errorSays(R.string.proof_photo_unreadable)
  }

  // The empty buffer of a failed compression would otherwise go off as the proof
  @Test
  fun aPhotoThatFailsToCompressSaysSoAndPicksNothing() {
    val failing =
        ProofPhotos(
            app,
            Dispatchers.Unconfined,
            share = { Uri.fromFile(it) },
            compress = { _, _ -> false },
        )
    show(FakeActivityResults(gallery = testImage(app, 80, 60)), photos = failing)

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertTrue(picked.isEmpty())
    errorSays(R.string.proof_photo_unreadable)
  }

  @Test
  fun aPhotoStillTooBigOnceShrunkSaysSoAndPicksNothing() {
    show(
        FakeActivityResults(gallery = testImage(app, 80, 60)),
        photos = proofPhotos(limitBytes = 1),
    )

    tap(C.Tag.PROOF_PHOTO_GALLERY)

    assertTrue(picked.isEmpty())
    errorSays(R.string.proof_photo_too_big)
  }

  @Test
  fun retakeClearsThePhotoAndDeletesItsCopy() {
    show(FakeActivityResults(gallery = testImage(app, 80, 60)))
    tap(C.Tag.PROOF_PHOTO_GALLERY)
    val copy = File(picked.single().path!!)

    tap(C.Tag.PROOF_PHOTO_RETAKE)

    assertEquals(1, retakes)
    assertFalse(copy.exists())
    node(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
  }

  @Test
  fun openingThePickerDeletesThePhotosLeftBehindButNotQueuedOnes() {
    val old = leftBehind(OLD_PHOTO)
    val queued = leftBehind(QUEUED_PHOTO)
    runBlocking { queue.enqueue(RESERVATION_ID, VENUE_ID, EXPLORER_UID, queued) }
    show(FakeActivityResults())

    assertFalse(old.exists())
    assertTrue(queued.exists())
  }

  // Otherwise the box stays empty, as if the photo were still loading, and the copy is sent
  @Test
  fun aPhotoThatCantBeShownIsDroppedAndTheBoxSaysWhy() {
    val broken =
        File(File(app.filesDir, "proofs").apply { mkdirs() }, "proof-broken.jpg").apply {
          writeText("not a photo")
        }
    show(FakeActivityResults(), photo = Uri.fromFile(broken))

    assertEquals(1, retakes)
    assertFalse(broken.exists())
    errorSays(R.string.proof_photo_unreadable)
    node(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
  }

  // The app passes no ProofPhotos, so the picker makes its own from the app's context
  @Test
  fun withoutProofPhotosThePickerMakesItsOwn() {
    compose.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides FakeActivityResults()) {
        AroundAppTheme {
          ProofPhotoPicker("Café Lumière", photo = null, {}, {}, keptPhotos = queue::keptPhotos)
        }
      }
    }

    node(C.Tag.PROOF_PHOTO_TAKE).assertIsDisplayed()
  }

  /** A small photo, as the camera app would take it. */
  private fun photo() = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)

  /** A photo named [name] in the proofs folder, written long before the picker opened. */
  private fun leftBehind(name: String) =
      File(File(app.filesDir, PROOFS_FOLDER).apply { mkdirs() }, name).apply {
        writeText(PHOTO_CONTENT)
        setLastModified(0)
      }

  private companion object {
    const val PROOFS_FOLDER = "proofs"
    const val PHOTO_CONTENT = "photo"
    const val OLD_PHOTO = "proof-old.jpg"
    const val QUEUED_PHOTO = "proof-queued.jpg"
  }
}

/** Holds what it's given until [runHeld], as a slow disk would, so a test can act in between. */
private class HeldDispatcher : CoroutineDispatcher() {
  private val held = ArrayDeque<Runnable>()

  override fun dispatch(context: CoroutineContext, block: Runnable) {
    held += block
  }

  /** Runs everything held so far, and tells whether there was anything. */
  fun runHeld(): Boolean {
    val any = held.isNotEmpty()
    while (held.isNotEmpty()) held.removeFirst().run()
    return any
  }
}

/**
 * Answers the picker's requests in place of Android and the other apps, and records them: the
 * camera permission with [permission], the camera by writing [camera] into its file (or cancelling
 * when null, leaving the empty file a camera app may have created, or failing when there is
 * [noCameraApp]), and the gallery with [gallery]. With [holdCamera], the camera stays open until
 * [finishCamera].
 */
internal class FakeActivityResults(
    private val permission: Boolean? = null,
    private val camera: Bitmap? = null,
    private val noCameraApp: Boolean = false,
    private val gallery: Uri? = null,
    private val holdCamera: Boolean = false,
) : ActivityResultRegistryOwner {
  val launches = mutableListOf<Pair<ActivityResultContract<*, *>, Any?>>()
  private var heldCamera: Pair<Int, Uri>? = null

  inline fun <reified T : ActivityResultContract<*, *>> inputsOf() =
      launches.filter { it.first is T }.map { it.second }

  /** Writes [camera] into the held camera's file and returns it to the picker. */
  fun finishCamera() {
    val (requestCode, target) = checkNotNull(heldCamera) { "The camera isn't open" }
    heldCamera = null
    takePhoto(requestCode, target)
  }

  private fun takePhoto(requestCode: Int, target: Uri) {
    val file = File(target.path!!)
    if (camera == null) {
      // A cancelled camera app may still leave the file it was given, empty
      file.createNewFile()
    } else {
      file.outputStream().use { camera.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
    activityResultRegistry.dispatchResult(requestCode, camera != null)
  }

  override val activityResultRegistry: ActivityResultRegistry =
      object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
          if (contract is TakePicture && noCameraApp) {
            throw ActivityNotFoundException("No camera app")
          }
          launches += contract to input
          when (contract) {
            is TakePicture ->
                if (holdCamera) heldCamera = requestCode to input as Uri
                else takePhoto(requestCode, input as Uri)
            is RequestPermission -> permission?.let { dispatchResult(requestCode, it) }
            is PickVisualMedia -> dispatchResult(requestCode, gallery)
            else -> error("Unexpected request: $contract")
          }
        }
      }
}
