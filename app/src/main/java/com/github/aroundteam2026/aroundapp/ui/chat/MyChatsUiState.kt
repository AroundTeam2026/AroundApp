// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

/** Where loading the explorer's chats stands. */
enum class MyChatsStatus {
  LOADING,
  LOADED,
  /** The chats couldn't be read, e.g. offline with nothing cached: the screen offers a retry. */
  FAILED,
}

/**
 * One open chat in "My chats" (#736), as the FF.1 frames (#720) show it.
 *
 * @property chatId The chat it opens.
 * @property otherUid The other explorer of the chat.
 * @property otherName Their display name, or null while unknown or blank: the screen then shows a
 *   placeholder name.
 * @property otherPictureUrl Their profile picture, or null for none.
 * @property closesAt When the chat closes, in epoch milliseconds; the screen shows the time left.
 * @property lastMessage The text of the chat's newest message, shown under the name; null while the
 *   chat has none.
 */
data class MyChatRow(
    val chatId: String,
    val otherUid: String,
    val otherName: String?,
    val otherPictureUrl: String?,
    val closesAt: Long,
    val lastMessage: String? = null,
)

/**
 * The explorer's open chats, newest first.
 *
 * @property now The time [rows] were last checked against, in epoch milliseconds: the screen shows
 *   each row's time left from it, and a chat leaves [rows] once it has closed.
 */
data class MyChatsUiState(
    val status: MyChatsStatus = MyChatsStatus.LOADING,
    val rows: List<MyChatRow> = emptyList(),
    val now: Long = 0L,
)
