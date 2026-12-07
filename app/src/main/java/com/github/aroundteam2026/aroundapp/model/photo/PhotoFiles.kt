// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import com.github.aroundteam2026.aroundapp.model.reservation.PROOF_PHOTO_LIMIT_BYTES
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A photo whose shrunk copy is still [PROOF_PHOTO_LIMIT_BYTES] or more, too big to upload. */
class PhotoTooBigException : IOException("The photo is still too big once shrunk")

/**
 * Prepares proof and profile photos in the app's private storage: a file for the camera app to
 * write into, a smaller JPEG copy of a taken or picked photo, and a preview.
 *
 * Unlike the cache, the system never clears app storage, so a copy survives the app closing until
 * `ProofUploadWorker` submits its proof; [discard] then deletes it, [discardStale] any left behind.
 * Copies stay under the [PROOF_PHOTO_LIMIT_BYTES] that `storage.rules` allow.
 *
 * @param context Reads the photos.
 * @param root Holds the photos' folder: app storage, the only one the FileProvider shares, or the
 *   cache for a screen that uploads at once without the camera, as the profile does.
 * @param io Where photos are decoded and written, off the main thread.
 * @param limitBytes A copy of this many bytes or more fails with [PhotoTooBigException].
 * @param share Turns a file there into the [Uri] the camera app writes to; FileProvider by default.
 * @param compress Writes a bitmap as a JPEG and says if it could; [Bitmap.compress] by default.
 */
class PhotoFiles(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val limitBytes: Int = PROOF_PHOTO_LIMIT_BYTES,
    private val share: (File) -> Uri = {
      FileProvider.getUriForFile(context, authority(context), it)
    },
    private val compress: (Bitmap, OutputStream) -> Boolean = { bitmap, out ->
      bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
    },
    private val root: File = context.filesDir,
) {
  private val folder: File
    get() = File(root, FOLDER).apply { mkdirs() }

  /**
   * A new, empty file for the camera app to write a photo into. Other apps can only write to it
   * through the returned `content://` [Uri], which the app's FileProvider grants them.
   */
  fun newCameraTarget(): Uri = share(File(folder, "camera-${UUID.randomUUID()}.jpg"))

  /**
   * Writes an upright JPEG copy of [source], scaled down to at most [MAX_EDGE] pixels on its longer
   * side; nothing on failure.
   *
   * @return The copy's `file://` [Uri]. `ProofUploadWorker` uses its file name as the proof's id,
   *   so it must stay unique.
   * @throws PhotoTooBigException If the copy is still too big to upload.
   * @throws IOException If [source] isn't a readable image, or the copy can't be compressed.
   */
  suspend fun shrink(source: Uri): Uri =
      withContext(io) {
        val bitmap = decode(source, MAX_EDGE)
        // Compressed in memory first, so a copy too big is never written
        val jpeg = ByteArrayOutputStream()
        val compressed =
            try {
              compress(bitmap, jpeg)
            } finally {
              bitmap.recycle()
            }
        // A failed compression leaves the buffer empty or cut short, which must never be the proof
        if (!compressed) throw IOException("The proof photo couldn't be compressed")
        if (jpeg.size() >= limitBytes) throw PhotoTooBigException()
        val copy = File(folder, "proof-${UUID.randomUUID()}.jpg")
        copy.outputStream().use(jpeg::writeTo)
        Uri.fromFile(copy)
      }

  /**
   * [photo], at most [PREVIEW_EDGE] pixels on its longer side, to show on screen. A plain [Bitmap],
   * so this class needs no UI library.
   *
   * @throws IOException If [photo] isn't a readable image.
   */
  suspend fun preview(photo: Uri): Bitmap = withContext(io) { decode(photo, PREVIEW_EDGE) }

  /**
   * Deletes [photo] if it is a camera target or copy in this folder; anything else, such as a
   * gallery photo, is left alone. Runs on [io].
   *
   * @return Whether a file was deleted; false, rather than a crash, if the path can't be resolved.
   */
  suspend fun discard(photo: Uri): Boolean =
      withContext(io) {
        val file =
            when {
              photo.scheme == ContentResolver.SCHEME_FILE -> photo.path?.let(::File)
              photo.scheme == ContentResolver.SCHEME_CONTENT &&
                  photo.authority == authority(context) ->
                  photo.lastPathSegment?.let { File(folder, it) }
              else -> null
            }
        try {
          file != null && file.canonicalFile.parentFile == folder.canonicalFile && file.delete()
        } catch (_: IOException) {
          false
        }
      }

  /**
   * Deletes camera targets and copies last written over [STALE_AFTER_MILLIS] before [now], except
   * those in [keep], such as copies queued to upload (#615). Runs on [io].
   *
   * @return How many files were deleted; one that can't be is left for next time.
   */
  suspend fun discardStale(
      keep: Set<File> = emptySet(),
      now: Long = System.currentTimeMillis(),
  ): Int =
      withContext(io) {
        val kept = keep.mapTo(HashSet()) { it.absoluteFile }
        folder.listFiles().orEmpty().count {
          now - it.lastModified() > STALE_AFTER_MILLIS && it.absoluteFile !in kept && it.delete()
        }
      }

  /** Decodes [uri], scaled down so that its longer side is at most [maxEdge] pixels. */
  private fun decode(uri: Uri, maxEdge: Int): Bitmap =
      ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) {
          decoder,
          info,
          _ ->
        val scale = maxEdge.toFloat() / maxOf(info.size.width, info.size.height)
        if (scale < 1f) {
          decoder.setTargetSize(
              (info.size.width * scale).roundToInt().coerceAtLeast(1),
              (info.size.height * scale).roundToInt().coerceAtLeast(1),
          )
        }
        // A software bitmap, as a hardware one can't be compressed
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      }

  companion object {
    /** The longest side of an uploaded proof photo, in pixels: sharp enough for the venue. */
    const val MAX_EDGE = 2048

    /** The longest side of the photo shown on screen, in pixels. */
    const val PREVIEW_EDGE = 1024

    /** How long [discardStale] keeps a camera target or copy not in its `keep` set: 7 days. */
    const val STALE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000

    private const val JPEG_QUALITY = 85
    private const val FOLDER = "proofs"

    /** The authority of the FileProvider the manifest declares for proof photos. */
    fun authority(context: Context) = "${context.packageName}.proofphotos"
  }
}
