// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import java.io.File

/** The preferences file [name] itself: what the next launch reads. */
fun prefsFile(context: Context, name: String) = File(context.dataDir, "shared_prefs/$name.xml")

/**
 * A Context whose every SharedPreferences write fails, the way `commit()` reports a full disk: a
 * relaxed mock's editor methods return relaxed editors, and their `commit()` returns false.
 */
fun failingPrefsContext(): Context = mockk {
  every { getSharedPreferences(any(), any()) } returns mockk(relaxed = true)
}
