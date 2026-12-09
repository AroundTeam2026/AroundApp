// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Builds the app's one [ReservationChatRepository], so ViewModels never depend on an
 * implementation.
 */
object ReservationChatRepositoryProvider {
  /** The app's reservation chats, read from and written to Firestore. */
  val repository: ReservationChatRepository by lazy {
    ReservationChatRepositoryFirestore(Firebase.firestore)
  }
}
