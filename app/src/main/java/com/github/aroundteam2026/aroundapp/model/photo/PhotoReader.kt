// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.photo

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * The bytes of [photo], read on the calling thread. Stops once it has at least [limit] bytes, so a
 * caller can refuse a too-large photo without loading it whole.
 *
 * @throws FileNotFoundException If the app may no longer read it.
 */
internal fun ContentResolver.readPhoto(photo: Uri, limit: Int): ByteArray {
  val stream = openInputStream(photo) ?: throw FileNotFoundException("Can't open $photo")
  return stream.use { it.readUntil(limit) }
}

/** Reads this stream until it ends or at least [limit] bytes were read, whichever comes first. */
private fun InputStream.readUntil(limit: Int): ByteArray {
  val bytes = ByteArrayOutputStream()
  val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
  while (bytes.size() < limit) {
    val read = read(buffer)
    if (read < 0) break
    bytes.write(buffer, 0, read)
  }
  return bytes.toByteArray()
}
