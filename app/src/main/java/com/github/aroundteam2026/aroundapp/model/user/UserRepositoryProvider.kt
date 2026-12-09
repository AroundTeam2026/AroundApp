// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.user

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/** Builds the app's one [UserRepository], so ViewModels never depend on an implementation. */
object UserRepositoryProvider {
  /** The app's user profiles, read from and written to Firestore. */
  val repository: UserRepository by lazy { UserRepositoryFirestore(Firebase.firestore) }
}
