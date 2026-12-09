// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.content.SharedPreferences
import java.io.IOException

/**
 * Writes this edit to disk before returning, and throws an [IOException] with [message] if that
 * failed. For stores whose writes must not be lost: KTX `edit {}` and `apply()` drop `commit()`'s
 * result, the only sign of a failure.
 */
internal fun SharedPreferences.Editor.commitOrThrow(message: String) {
  if (!commit()) throw IOException(message)
}
