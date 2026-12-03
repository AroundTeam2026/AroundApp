// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.photo

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

/** A plain PNG of [width] by [height] pixels in the cache, as a photo picked from the gallery. */
internal fun testImage(app: Application, width: Int, height: Int): Uri {
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val file = File.createTempFile("picked", ".png", app.cacheDir)
  file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  return Uri.fromFile(file)
}
