// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/** Builds the app's [CompletionRepository], so ViewModels never depend on an implementation. */
object CompletionRepositoryProvider {
  /** The Firestore repository, shared by every screen. */
  val repository: CompletionRepository by lazy { CompletionRepositoryFirestore(Firebase.firestore) }
}
