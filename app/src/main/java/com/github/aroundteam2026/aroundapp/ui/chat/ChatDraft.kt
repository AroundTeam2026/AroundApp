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
 * The message being written in a chat, for the ViewModels of both kinds of chat. Messages are sent
 * in [scope].
 */
internal class ChatDraft(private val scope: CoroutineScope) {
  private val mutableText = MutableStateFlow("")

  /** The text typed so far. */
  val text: StateFlow<String> = mutableText.asStateFlow()

  private val mutableSendFailed = MutableStateFlow(false)

  /** Whether the last send failed, until [clearError] or the next send. */
  val sendFailed: StateFlow<Boolean> = mutableSendFailed.asStateFlow()

  /** Replaces the text with [text]. */
  fun set(text: String) {
    mutableText.value = text
  }

  /**
   * Clears the text and gives it, trimmed, to [deliver]. Does nothing for a blank or too long text
   * (see [isValidMessageText]). If [deliver] throws, the text comes back, unless something new was
   * typed meanwhile, and [sendFailed] is set.
   */
  fun send(deliver: suspend (text: String) -> Unit) {
    val text = mutableText.value.trim()
    if (!isValidMessageText(text)) return
    mutableText.value = ""
    mutableSendFailed.value = false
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
   * Puts [text], a message that couldn't be sent, back to send again, unless something new was
   * typed meanwhile, and sets [sendFailed].
   */
  fun giveBack(text: String) {
    // Something typed meanwhile is kept: the failed text would replace it
    mutableText.update { current -> current.ifBlank { text } }
    mutableSendFailed.value = true
  }

  /** Clears [sendFailed], once the screen has shown it. */
  fun clearError() {
    mutableSendFailed.value = false
  }

  private companion object {
    const val TAG = "ChatDraft"
  }
}
