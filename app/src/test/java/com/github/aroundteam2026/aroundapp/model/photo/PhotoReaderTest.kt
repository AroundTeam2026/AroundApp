// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.photo

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Tests how a photo is read from the phone. */
@RunWith(RobolectricTestRunner::class)
class PhotoReaderTest {
  private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
  private val photo = Uri.parse("content://photos/1")

  private fun store(bytes: ByteArray): ByteArrayInputStream =
      ByteArrayInputStream(bytes).also { shadowOf(resolver).registerInputStream(photo, it) }

  @Test
  fun aPhotoUnderTheLimitIsReadWhole() {
    val bytes = ByteArray(20_000) { it.toByte() }
    store(bytes)

    assertArrayEquals(bytes, resolver.readPhoto(photo, limit = 20_001))
  }

  @Test
  fun aLargerPhotoIsReadJustPastTheLimit() {
    val stream = store(ByteArray(1_000_000))

    assertTrue(resolver.readPhoto(photo, limit = 20_000).size >= 20_000)
    assertTrue("The rest is never loaded", stream.available() > 900_000)
  }
}
