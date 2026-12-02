// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Builds the app's [PresenceRepository], so ViewModels never depend on an implementation.
 *
 * Presences live in Firestore, so explorers see each other. Every screen shares the one repository.
 */
object PresenceRepositoryProvider {
  /** The app's explorer presences, read from and written to Firestore. */
  val repository: PresenceRepository by lazy { PresenceRepositoryFirestore(Firebase.firestore) }
}
