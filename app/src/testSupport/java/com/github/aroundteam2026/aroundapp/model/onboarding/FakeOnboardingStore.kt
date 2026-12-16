// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.onboarding

import java.io.IOException

/**
 * [OnboardingStore] in memory. Pass the uids that have [seen] the pages already, or set
 * [failWrites] to make [markSeen] fail as a full disk would.
 */
class FakeOnboardingStore(vararg seen: String) : OnboardingStore {
  val seen = seen.toMutableSet()
  var failWrites = false

  override suspend fun wasSeen(uid: String) = uid in seen

  override suspend fun markSeen(uid: String) {
    if (failWrites) throw IOException("Disk full")
    seen += uid
  }
}

/** The explorer the onboarding tests sign in as. */
const val ALICE = "alice"

/** Another explorer on the same phone. */
const val BOB = "bob"
