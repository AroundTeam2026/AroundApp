// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.picture

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [bytes] as a picture decoded on [dispatcher], or null if they aren't an image. A picture whose
 * longest side reaches twice [maxEdge] is shrunk by a power of two, as `BitmapFactory` samples, so
 * that side ends at least [maxEdge] and under twice it. An avatar is small, so it never keeps a
 * full-size photo in memory.
 */
internal suspend fun decodeAvatar(
    bytes: ByteArray,
    maxEdge: Int = AVATAR_EDGE_PX,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): ImageBitmap? =
    withContext(dispatcher) {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
      var sample = 1
      while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
      val options = BitmapFactory.Options().apply { inSampleSize = sample }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

/** The longest side an avatar is decoded at: its 32 dp even on the densest screens. */
private const val AVATAR_EDGE_PX = 128

/** The longest side a profile avatar's picture is decoded at: its 64 dp on the densest screens. */
internal const val PROFILE_AVATAR_EDGE_PX = 256

/**
 * The longest side an explorer's picture is decoded at on the map: the 96 dp of their profile sheet
 * on the densest screens, so the one picture also serves their pin and their card.
 */
internal const val EXPLORER_PICTURE_EDGE_PX = 384
