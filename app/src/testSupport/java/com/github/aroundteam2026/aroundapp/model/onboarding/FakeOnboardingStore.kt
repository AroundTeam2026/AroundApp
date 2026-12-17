// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import java.io.IOException

/**
 * [OnboardingStore] in memory. Pass the uids that have [seen] the pages already, or set
 * [failWrites] to make [markSeen] and [markDone] fail as a full disk would.
 */
class FakeOnboardingStore(vararg seen: String) : OnboardingStore {
  val seen = seen.toMutableSet()
  var failWrites = false

  /** The version of each tutorial finished, by uid and tutorial id. */
  val done = mutableMapOf<Pair<String, String>, Int>()

  override suspend fun wasSeen(uid: String) = uid in seen

  override suspend fun markSeen(uid: String) {
    if (failWrites) throw IOException("Disk full")
    seen += uid
  }

  override suspend fun doneVersion(uid: String, tutorialId: String) = done[uid to tutorialId]

  override suspend fun markDone(uid: String, tutorialId: String, version: Int) {
    if (failWrites) throw IOException("Disk full")
    done[uid to tutorialId] = version
  }
}

/** The explorer the onboarding tests sign in as. */
const val ALICE = "alice"

/** Another explorer on the same phone. */
const val BOB = "bob"
