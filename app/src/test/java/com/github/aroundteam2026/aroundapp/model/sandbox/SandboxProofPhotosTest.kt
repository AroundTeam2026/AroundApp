// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.PROOF_PHOTO_LIMIT_BYTES
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Tests a tutorial's proof photos: [SandboxProofPhotoRepository] and [SandboxProofUploadQueue]. */
@RunWith(AndroidJUnit4::class)
class SandboxProofPhotosTest {
  @get:Rule val folder = TemporaryFolder()

  private val booked = approvedBooking(ProofType.PHOTO)
  private val world = booked.first
  private val id = booked.second
  private val queue = SandboxProofUploadQueue(world, Dispatchers.Unconfined)
  private var readPhoto: () -> ByteArray = { byteArrayOf(1, 2, 3) }
  private val photos = SandboxProofPhotoRepository(world.proofPhotos) { readPhoto() }

  @Test
  fun uploadedPhotosAreReadBackEachFromItsOwnLocation() = runTest {
    val first = photos.upload(id, Uri.EMPTY).getOrThrow()
    readPhoto = { byteArrayOf(4) }
    val second = photos.upload(id, Uri.EMPTY).getOrThrow()

    assertNotEquals(first, second)
    assertArrayEquals(byteArrayOf(1, 2, 3), photos.download(first).getOrThrow())
    assertArrayEquals(byteArrayOf(4), photos.download(second).getOrThrow())
  }

  @Test
  fun changingADownloadedPhotoKeepsTheStoredOne() = runTest {
    val location = photos.upload(id, Uri.EMPTY).getOrThrow()
    photos.download(location).getOrThrow()[0] = 9

    assertArrayEquals(byteArrayOf(1, 2, 3), photos.download(location).getOrThrow())
  }

  @Test
  fun anUnreadableTooBigOrMissingPhotoIsAFailure() = runTest {
    readPhoto = { throw IOException("gone") }
    assertTrue(photos.upload(id, Uri.EMPTY).exceptionOrNull() is IOException)

    readPhoto = { ByteArray(PROOF_PHOTO_LIMIT_BYTES) }
    assertTrue(photos.upload(id, Uri.EMPTY).exceptionOrNull() is IllegalArgumentException)

    val missing = photos.download("gs://sandbox/none").exceptionOrNull()
    assertTrue("$missing", missing is NoSuchElementException)
  }

  @Test
  fun aQueuedPhotoIsSentAtOnceAndItsCopyDeleted() = runTest {
    val photo = folder.newFile().apply { writeBytes(byteArrayOf(7)) }

    queue.enqueue(id, "venue", "ada", photo).getOrThrow()

    val sent = world.state.value.completions.single()
    assertEquals(CompletionStatus.PENDING, sent.status)
    val location = (sent.proof as Proof.Photo).location
    assertArrayEquals(byteArrayOf(7), photos.download(location).getOrThrow())
    assertFalse(photo.exists())
    assertTrue(queue.waiting.first().isEmpty())
    assertTrue(queue.failed.first().isEmpty())
  }

  @Test
  fun aRefusedPhotoKeepsItsCopy() = runTest {
    val photo = folder.newFile()

    assertRefused(queue.enqueue(id, "venue", "eve", photo))

    assertTrue(photo.exists())
  }

  @Test
  fun aMissingCopyIsAFailure() = runTest {
    val queued = queue.enqueue(id, "venue", "ada", folder.root.resolve("missing.jpg"))

    assertTrue("$queued", queued.exceptionOrNull() is FileNotFoundException)
    assertTrue(world.state.value.completions.isEmpty())
  }

  // An empty set would let the completion screen delete copies the real queue still has to upload
  @Test
  fun theKeptPhotosAreUnknownSoNoRealCopyIsDeleted() = runTest {
    assertTrue(queue.keptPhotos().isFailure)
  }

  @Test
  fun nothingIsLeftToRetryOrCancel() = runTest {
    assertTrue(queue.retry(id).exceptionOrNull() is NoSuchElementException)
    assertTrue(queue.cancel(id).isSuccess)
    assertTrue(queue.cancelAll().isSuccess)
  }
}
