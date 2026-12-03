// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.chat

import kotlinx.coroutines.CompletableDeferred

/**
 * A [FakeDirectChatRepository] whose [startChat] records who it is asked for and does not answer
 * before [gate] completes, so a test can act while a chat is still being started.
 *
 * @param chats The repository that answers once the gate is open.
 * @param swallowCancellation Whether a call cancelled while it waits returns the cancellation as a
 *   failed result instead of throwing it, as a repository that catches everything would.
 */
class GatedDirectChats(
    private val chats: FakeDirectChatRepository,
    private val swallowCancellation: Boolean = false,
) : DirectChatRepository by chats {
  /** Who [startChat] was asked for, as (my uid, other uid), in order. */
  val asked = mutableListOf<Pair<String, String>>()

  /** While set, [startChat] waits for it to complete before it answers. */
  var gate: CompletableDeferred<Unit>? = null

  override suspend fun startChat(myUid: String, otherUid: String): Result<String> {
    asked += myUid to otherUid
    if (swallowCancellation) {
      runCatching { gate?.await() }
          .onFailure {
            return Result.failure(it)
          }
    } else {
      gate?.await()
    }
    return chats.startChat(myUid, otherUid)
  }
}
