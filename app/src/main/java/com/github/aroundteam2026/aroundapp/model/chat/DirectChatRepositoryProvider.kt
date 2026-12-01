// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Builds the app's [DirectChatRepository], so ViewModels never depend on an implementation.
 *
 * Chats live in Firestore, so both explorers see the same messages. Every screen shares the one
 * repository.
 */
object DirectChatRepositoryProvider {
  /** The app's direct chats, read from and written to Firestore. */
  val repository: DirectChatRepository by lazy { DirectChatRepositoryFirestore(Firebase.firestore) }
}
