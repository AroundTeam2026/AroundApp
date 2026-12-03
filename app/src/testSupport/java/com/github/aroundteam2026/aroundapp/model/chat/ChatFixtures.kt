// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

/** Values shared by the chat tests: [ME] chats with [LENA], named [LENA_NAME], at [NOW]. */
object ChatFixtures {
  const val ME = "me"
  const val LENA = "lena"
  const val LENA_NAME = "Lena M."
  /** Noon, 1 December 2026, in UTC. */
  const val NOW = 1_796_126_400_000L
  const val MINUTE = 60_000L
  const val HOUR = 60 * MINUTE
}
