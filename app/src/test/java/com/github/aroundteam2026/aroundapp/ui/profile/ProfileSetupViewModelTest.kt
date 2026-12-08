// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProfileSetupViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val users = FakeUserRepository()
  private val pictures = FakeUserPictureRepository()
  private val connectivity = FakeConnectivityRepository()
  private val uid = "explorer"

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private suspend fun create(name: String = "", pictureUrl: String? = null) {
    users.createUser(User(uid, name, Role.EXPLORER, 12L, pictureUrl)).getOrThrow()
  }

  @Test
  fun blankSavedNameRequiresSetupAndANameAlreadySavedOpensHome() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.SETUP, model.destination.value)
        users.updateProfile(uid, "Ada", null).getOrThrow()
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.HOME, model.destination.value)
      }

  // The screen waits to say so, but this can't succeed once disconnected
  @Test
  fun savingDoesNothingAtOnceWhenThePhoneDisconnects() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()

        connectivity.online.value = false
        runCurrent()
        assertFalse(model.offline.value)
        model.setName("Ada")
        model.save()
        advanceUntilIdle()

        assertEquals("", users.getUser(uid)?.displayName)
      }

  // Saving uploads the picture and writes on the server, so it waits for a connection
  @Test
  fun offlineSavingDoesNothingAndWorksAgainBackOnline() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        connectivity.online.value = false
        advanceUntilIdle()
        assertTrue(model.offline.value)

        model.setName("Ada")
        model.save()
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.SETUP, model.destination.value)
        // Nothing was written: the saved name is still blank
        assertEquals("", users.getUser(uid)?.displayName)

        connectivity.online.value = true
        advanceUntilIdle()
        assertFalse(model.offline.value)
        model.save()
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.HOME, model.destination.value)
      }

  @Test
  fun missingProfileDoesNotOpenHome() =
      runTest(dispatcher) {
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.ERROR, model.destination.value)
      }

  @Test
  fun retryAfterAFailedReadReachesSetup() =
      runTest(dispatcher) {
        create()
        var reads = 0
        val flaky =
            object : UserRepository by users {
              override fun observeUser(uid: String): Flow<User?> =
                  if (reads++ == 0) flow { throw IllegalStateException("offline") }
                  else users.observeUser(uid)
            }
        val model = ProfileSetupViewModel(uid, flaky, pictures, connectivity)
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.ERROR, model.destination.value)

        model.retry()
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.SETUP, model.destination.value)
        assertEquals(2, reads)
      }

  @Test
  fun rejectsBlankAndOverlongNamesWithoutWriting() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.setName("  ")
        model.save()
        assertEquals(ProfileSetupError.NAME_REQUIRED, model.form.value.error)
        model.setName("x".repeat(101))
        model.save()
        assertEquals(ProfileSetupError.NAME_TOO_LONG, model.form.value.error)
        assertEquals("", users.getUser(uid)?.displayName)
      }

  @Test
  fun savesTrimmedNameWithoutPhotoAndPreservesRoleAndCreationTime() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.setName("  Ada  ")
        model.save()
        advanceUntilIdle()
        assertEquals(User(uid, "Ada", Role.EXPLORER, 12L), users.getUser(uid))
        assertEquals(ProfileSetupDestination.HOME, model.destination.value)
        assertFalse(model.form.value.saving)
      }

  @Test
  fun failedUploadKeepsTheFormForRetry() =
      runTest(dispatcher) {
        create()
        pictures.failure = IllegalStateException("offline")
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        val photo = Uri.parse("content://photos/avatar")
        model.setName("Ada")
        model.setPhoto(photo)
        model.save()
        advanceUntilIdle()
        assertEquals(ProfileSetupError.SAVE_FAILED, model.form.value.error)
        assertEquals(photo, model.form.value.photo)
        assertEquals("", users.getUser(uid)?.displayName)
        pictures.failure = null
        model.save()
        advanceUntilIdle()
        assertEquals("Ada", users.getUser(uid)?.displayName)
        assertTrue(users.getUser(uid)?.pictureUrl?.contains("user-pictures/$uid/") == true)
      }

  @Test
  fun retryAfterProfileWriteFailureReusesTheUploadedPicture() =
      runTest(dispatcher) {
        create()
        var uploads = 0
        var refuseWrite = true
        val pictureRepository =
            object : UserPictureRepository by pictures {
              override suspend fun upload(uid: String, photo: Uri): Result<String> {
                uploads++
                return pictures.upload(uid, photo)
              }
            }
        val profileRepository =
            object : UserRepository by users {
              override suspend fun updateProfile(
                  uid: String,
                  displayName: String,
                  pictureUrl: String?,
              ): Result<Unit> =
                  if (refuseWrite) Result.failure(IllegalStateException("offline"))
                  else users.updateProfile(uid, displayName, pictureUrl)
            }
        val model = ProfileSetupViewModel(uid, profileRepository, pictureRepository, connectivity)
        advanceUntilIdle()
        model.setName("Ada")
        model.setPhoto(Uri.parse("content://photos/avatar"))
        model.save()
        advanceUntilIdle()
        assertEquals(ProfileSetupError.SAVE_FAILED, model.form.value.error)
        assertNull(users.getUser(uid)?.pictureUrl)
        refuseWrite = false
        model.save()
        advanceUntilIdle()
        assertEquals(1, uploads)
        assertEquals(ProfileSetupDestination.HOME, model.destination.value)
      }

  @Test
  fun repeatedSaveWhileUploadIsPendingStartsOnlyOneUpload() =
      runTest(dispatcher) {
        create()
        val release = CompletableDeferred<Unit>()
        var uploads = 0
        val delayedPictures =
            object : UserPictureRepository by pictures {
              override suspend fun upload(uid: String, photo: Uri): Result<String> {
                uploads++
                release.await()
                return pictures.upload(uid, photo)
              }
            }
        val model = ProfileSetupViewModel(uid, users, delayedPictures, connectivity)
        advanceUntilIdle()
        model.setName("Ada")
        model.setPhoto(Uri.parse("content://photos/avatar"))
        model.save()
        model.save()
        runCurrent()
        assertEquals(1, uploads)
        assertTrue(model.form.value.saving)
        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.HOME, model.destination.value)
      }

  @Test
  fun editingOnlyTheNameKeepsTheSavedPictureRoleAndCreationTime() =
      runTest(dispatcher) {
        create("Ada", "gs://old-picture")
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        assertEquals("Ada", model.form.value.name)
        model.setName(" Bea ")
        model.save()
        advanceUntilIdle()
        assertEquals(User(uid, "Bea", Role.EXPLORER, 12L, "gs://old-picture"), users.getUser(uid))
        assertFalse(model.editing.value)
      }

  @Test
  fun replacingAndRemovingThePictureUseTheSameProfileWrite() =
      runTest(dispatcher) {
        create("Ada", "gs://old-picture")
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        model.setPhoto(Uri.parse("content://photos/new"))
        model.save()
        advanceUntilIdle()
        assertTrue(users.getUser(uid)?.pictureUrl?.contains("user-pictures/$uid/") == true)
        model.startEditing()
        model.removePhoto()
        model.save()
        advanceUntilIdle()
        assertNull(users.getUser(uid)?.pictureUrl)
        assertEquals("Ada", users.getUser(uid)?.displayName)
      }

  @Test
  fun editFailureKeepsTheDraftAndAllowsRetryOrCancel() =
      runTest(dispatcher) {
        create("Ada", "gs://old-picture")
        var fail = true
        val failing =
            object : UserRepository by users {
              override suspend fun updateProfile(
                  uid: String,
                  displayName: String,
                  pictureUrl: String?,
              ) =
                  if (fail) Result.failure(IllegalStateException("offline"))
                  else users.updateProfile(uid, displayName, pictureUrl)
            }
        val model = ProfileSetupViewModel(uid, failing, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        model.setName("Bea")
        model.save()
        advanceUntilIdle()
        assertTrue(model.editing.value)
        assertEquals("Bea", model.form.value.name)
        assertEquals(ProfileSetupError.SAVE_FAILED, model.form.value.error)
        assertEquals("Ada", users.getUser(uid)?.displayName)
        fail = false
        model.save()
        advanceUntilIdle()
        assertEquals("Bea", users.getUser(uid)?.displayName)
        model.startEditing()
        model.setName("Not saved")
        model.cancelEditing()
        model.startEditing()
        assertEquals("Bea", model.form.value.name)
      }

  @Test
  fun removingAPickedPhotoClearsItAndSavesNoPicture() =
      runTest(dispatcher) {
        create("Ada", "gs://old-picture")
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        model.setPhoto(Uri.parse("content://photos/new"))
        model.removePhoto()
        assertNull(model.form.value.photo)
        assertTrue(model.form.value.removePhoto)
        model.save()
        advanceUntilIdle()
        assertNull(users.getUser(uid)?.pictureUrl)
      }

  @Test
  fun pickingAPhotoAfterRemovingUploadsIt() =
      runTest(dispatcher) {
        create("Ada", "gs://old-picture")
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        model.removePhoto()
        model.setPhoto(Uri.parse("content://photos/new"))
        assertFalse(model.form.value.removePhoto)
        model.save()
        advanceUntilIdle()
        assertTrue(users.getUser(uid)?.pictureUrl?.contains("user-pictures/$uid/") == true)
      }

  @Test
  fun cancellingIsIgnoredWhileTheEditSaves() =
      runTest(dispatcher) {
        create("Ada")
        val written = CompletableDeferred<Result<Unit>>()
        val slow =
            object : UserRepository by users {
              override suspend fun updateProfile(
                  uid: String,
                  displayName: String,
                  pictureUrl: String?,
              ) = written.await().also { users.updateProfile(uid, displayName, pictureUrl) }
            }
        val model = ProfileSetupViewModel(uid, slow, pictures, connectivity)
        advanceUntilIdle()
        model.startEditing()
        model.setName("Bea")
        model.save()
        runCurrent()
        model.cancelEditing()
        assertTrue(model.editing.value)

        written.complete(Result.success(Unit))
        advanceUntilIdle()
        assertFalse(model.editing.value)
        assertEquals("Bea", users.getUser(uid)?.displayName)
      }

  @Test
  fun editingOnlyOpensOnceTheProfileIsComplete() =
      runTest(dispatcher) {
        create()
        val model = ProfileSetupViewModel(uid, users, pictures, connectivity)
        advanceUntilIdle()
        assertEquals(ProfileSetupDestination.SETUP, model.destination.value)
        model.setName("Draft")
        model.startEditing()
        assertFalse(model.editing.value)
        assertEquals("Draft", model.form.value.name)
      }

  /** The ViewModel, decoding every downloaded picture as [picture]. */
  private fun withPicture(picture: ImageBitmap) =
      ProfileSetupViewModel(uid, users, pictures, connectivity) { picture }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theSavedPictureIsShownOnceDownloaded() =
      runTest(dispatcher) {
        create("Ada", pictures.upload(uid, Uri.parse("content://photos/ada")).getOrThrow())
        val picture = ImageBitmap(1, 1)

        val model = withPicture(picture)
        advanceUntilIdle()

        assertSame(picture, model.picture.value)
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun withoutASavedPictureNoneIsDownloadedOrShown() =
      runTest(dispatcher) {
        create("Ada")

        val model = withPicture(ImageBitmap(1, 1))
        advanceUntilIdle()

        assertNull(model.picture.value)
        assertEquals(emptyList<String>(), pictures.downloads)
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aFailedDownloadShowsNoPicture() =
      runTest(dispatcher) {
        create("Ada", pictures.upload(uid, Uri.parse("content://photos/ada")).getOrThrow())
        pictures.failure = IllegalStateException("Offline")

        val model = withPicture(ImageBitmap(1, 1))
        advanceUntilIdle()

        assertNull(model.picture.value)
      }

  // A download mostly fails for want of a network, so coming back online tries it again
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aFailedDownloadIsTriedAgainOnceBackOnline() =
      runTest(dispatcher) {
        create("Ada", pictures.upload(uid, Uri.parse("content://photos/ada")).getOrThrow())
        pictures.failure = IllegalStateException("Offline")
        val picture = ImageBitmap(1, 1)
        val model = withPicture(picture)
        advanceUntilIdle()
        connectivity.online.value = false
        advanceUntilIdle()

        pictures.failure = null
        connectivity.online.value = true
        advanceUntilIdle()

        assertSame(picture, model.picture.value)
      }

  // The ViewModel follows the profile: a picture saved from the edit form shows at once
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aNewlySavedPictureIsShown() =
      runTest(dispatcher) {
        create("Ada")
        val picture = ImageBitmap(1, 1)
        val model = withPicture(picture)
        advanceUntilIdle()

        model.startEditing()
        model.setPhoto(Uri.parse("content://photos/new"))
        model.save()
        advanceUntilIdle()

        assertSame(picture, model.picture.value)
      }
}
