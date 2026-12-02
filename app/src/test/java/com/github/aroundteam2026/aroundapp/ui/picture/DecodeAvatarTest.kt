// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.picture

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** An avatar is decoded small, and bytes that aren't an image give no avatar. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DecodeAvatarTest {
  private val dispatcher = UnconfinedTestDispatcher()

  @Test
  fun decodeAvatarShrinksABigPictureToTheAvatarsSize() =
      runTest(dispatcher) {
        val big = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { big.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val avatar = checkNotNull(decodeAvatar(png.toByteArray(), maxEdge = 128, dispatcher))

        assertEquals(128, avatar.width)
        assertEquals(64, avatar.height)
      }

  @Test
  fun decodeAvatarGivesNullForBytesThatArentAnImage() =
      runTest(dispatcher) {
        assertNull(decodeAvatar(byteArrayOf(1, 2, 3), dispatcher = dispatcher))
      }
}
