// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
package com.github.aroundteam2026.aroundapp.model.auth

import kotlinx.coroutines.flow.StateFlow

/**
 * Signs users up, in and out, and exposes who is signed in.
 *
 * Every call returns the signed-in user's uid on success, or fails with an [AuthError]. A failed
 * call never changes [currentUserId]: whoever was signed in before stays signed in.
 */
interface AuthRepository {
  /** The uid of the signed-in user, or null when nobody is signed in. */
  val currentUserId: StateFlow<String?>

  /**
   * Creates an account with [email] and [password] and signs it in. Emails ignore case and
   * surrounding spaces.
   *
   * @return The new account's uid, or a failure: [AuthError.InvalidEmail] for a malformed [email],
   *   [AuthError.WeakPassword] for a too short [password], [AuthError.EmailAlreadyInUse] if the
   *   email is taken, or [AuthError.Network] if Firebase can't be reached.
   */
  suspend fun signUpWithEmail(email: String, password: String): Result<String>

  /**
   * Signs in to the existing account with [email] and [password]. Emails ignore case and
   * surrounding spaces; passwords are case-sensitive.
   *
   * @return The account's uid, or a failure: [AuthError.InvalidEmail] for a malformed [email],
   *   [AuthError.InvalidCredentials] for a wrong password or unknown email (deliberately not told
   *   apart), or [AuthError.Network] if Firebase can't be reached.
   */
  suspend fun signInWithEmail(email: String, password: String): Result<String>

  /**
   * Signs in with a Google ID token from Credential Manager, creating the account on first use.
   *
   * @return The account's uid, or a failure with [AuthError.InvalidCredentials] if the token is
   *   rejected, or [AuthError.Network] if Firebase can't be reached.
   */
  suspend fun signInWithGoogle(idToken: String): Result<String>

  /**
   * Creates an account with a Google credential. An existing account fails with
   * [AuthError.EmailAlreadyInUse] without its session ever being published; send its owner to
   * [signInWithGoogle]. A blank token, a signed-in session or another sign-up in progress fails
   * with [AuthError.InvalidCredentials].
   */
  suspend fun signUpWithGoogle(idToken: String): Result<String>

  /** Signs the current user out. Does nothing if nobody is signed in. */
  fun signOut()
}
