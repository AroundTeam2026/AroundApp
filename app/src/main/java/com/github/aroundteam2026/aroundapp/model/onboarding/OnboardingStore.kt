// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

/**
 * Remembers which explorers and venues have seen the first-run pages on this phone, so each sees
 * them once, and which tutorials each has finished.
 *
 * It is kept per uid: a second account signing in on the same phone hasn't seen them yet.
 */
interface OnboardingStore {
  /** Returns true once the account [uid] has finished or skipped the pages on this phone. */
  suspend fun wasSeen(uid: String): Boolean

  /**
   * Records that the account [uid] has seen the pages, and returns once that is on disk.
   *
   * @throws java.io.IOException If it couldn't be written. The pages then show again next launch.
   */
  suspend fun markSeen(uid: String)

  /** The version of the tutorial [tutorialId] that [uid] last finished here, or null if none. */
  suspend fun doneVersion(uid: String, tutorialId: String): Int?

  /**
   * Records that [uid] finished [version] of the tutorial [tutorialId], and returns once that is on
   * disk.
   *
   * @throws java.io.IOException If it couldn't be written. The tutorial then counts as not done.
   */
  suspend fun markDone(uid: String, tutorialId: String, version: Int)
}
