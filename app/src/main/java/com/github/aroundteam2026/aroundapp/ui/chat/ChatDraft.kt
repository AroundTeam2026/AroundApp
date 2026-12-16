// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.util.Log
import com.github.aroundteam2026.aroundapp.model.chat.isValidMessageText
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A message the server refused after it waited to send, e.g. as the chat closed meanwhile (#915).
 * Only this phone still shows it; nobody else got it.
 *
 * @property id Its id on screen, which no stored message's id can be.
 * @property text What it says.
 * @property sentAt When it was sent, by the phone's clock, in epoch milliseconds.
 */
internal data class RefusedMessage(val id: String, val text: String, val sentAt: Long)

/**
 * The message being written in a chat, for the ViewModels of both kinds of chat, and the messages
 * the server refused after they waited to send. Messages are sent in [scope].
 */
internal class ChatDraft(private val scope: CoroutineScope) {
  private val _text = MutableStateFlow("")

  /** The text typed so far. */
  val text: StateFlow<String> = _text.asStateFlow()

  private val _sendFailed = MutableStateFlow(false)

  /** Whether the last send failed, until [clearError] or the next send. */
  val sendFailed: StateFlow<Boolean> = _sendFailed.asStateFlow()

  private val _notSent = MutableStateFlow<List<RefusedMessage>>(emptyList())

  /** The messages the server refused after they waited to send, oldest first. See [refused]. */
  val notSent: StateFlow<List<RefusedMessage>> = _notSent.asStateFlow()

  /** Replaces the text with [text]. */
  fun set(text: String) {
    _text.value = text
  }

  /**
   * Clears the text and gives it, trimmed, to [deliver]. Does nothing for a blank or too long text
   * (see [isValidMessageText]). If [deliver] throws, the text comes back, unless something new was
   * typed meanwhile, and [sendFailed] is set.
   */
  fun send(deliver: suspend (text: String) -> Unit) {
    val text = _text.value.trim()
    if (!isValidMessageText(text)) return
    _text.value = ""
    _sendFailed.value = false
    scope.launch {
      try {
        deliver(text)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Sending a message failed", e)
        giveBack(text)
      }
    }
  }

  /**
   * Keeps [text], sent at [sentAt] and then refused by the server once it had waited to send, in
   * [notSent], and gives it back to send again, as a failed send, if [chatOpen].
   */
  fun refused(text: String, sentAt: Long, chatOpen: Boolean) {
    Log.w(TAG, "A message that waited to send was refused")
    _notSent.update { it + RefusedMessage("$NOT_SENT_ID_PREFIX${it.size}", text, sentAt) }
    if (chatOpen) giveBack(text)
  }

  /**
   * Puts [text], a message that couldn't be sent, back to send again, unless something new was
   * typed meanwhile, and sets [sendFailed].
   */
  private fun giveBack(text: String) {
    // Something typed meanwhile is kept: the failed text would replace it
    _text.update { current -> current.ifBlank { text } }
    _sendFailed.value = true
  }

  /** Clears [sendFailed], once the screen has shown it. */
  fun clearError() {
    _sendFailed.value = false
  }

  private companion object {
    const val TAG = "ChatDraft"

    /** Starts the ids of the [RefusedMessage]s, which no stored message id can. */
    const val NOT_SENT_ID_PREFIX = "not-sent-"
  }
}
