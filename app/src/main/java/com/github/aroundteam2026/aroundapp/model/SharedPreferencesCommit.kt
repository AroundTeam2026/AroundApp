// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.content.SharedPreferences
import java.io.IOException

/**
 * Writes this edit to disk before returning, and throws an [IOException] with [message] if that
 * failed.
 *
 * The stores in SharedPreferences whose writes must not be lost, such as the pending role, use it
 * instead of the KTX `edit {}` or `apply()`, which drop `commit()`'s result: the only sign that a
 * write failed.
 */
internal fun SharedPreferences.Editor.commitOrThrow(message: String) {
  if (!commit()) throw IOException(message)
}
