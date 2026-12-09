// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.auth

/**
 * Holds the app's one [AuthRepository], so every screen and a recreated activity see the same
 * session, and its auth listener is added only once.
 */
object AuthRepositoryProvider {
  /** The app's authentication, backed by Firebase Authentication and created on first use. */
  val repository: AuthRepository by lazy { AuthRepositoryFirebase() }
}
