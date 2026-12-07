// Co-authored-by: OpenAI Codex
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>

package com.github.aroundteam2026.aroundapp.model.user

/**
 * A user profile. It holds no email, which Firebase Auth has. Any signed-in user may get a profile
 * by uid, but not list them.
 *
 * @property uid The account's Firebase Auth uid, also the profile's document id.
 * @property displayName The name other users see; empty until the user sets it.
 * @property role The account type, or null until registration saves it; it never changes after.
 * @property createdAt When the profile was created, in epoch milliseconds.
 * @property pictureUrl The Cloud Storage location of the profile picture, or null when unset.
 */
data class User(
    val uid: String,
    val displayName: String,
    val role: Role?,
    val createdAt: Long,
    val pictureUrl: String? = null,
)
