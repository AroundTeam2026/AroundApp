// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.ChatMessage
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.isOpenAt
import com.github.aroundteam2026.aroundapp.model.chat.isValidMessageText
import com.github.aroundteam2026.aroundapp.model.chat.otherMemberOf
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.observeProfiles
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the chat [chatId] as the signed-in explorer sees it: the messages, the other explorer's
 * name and picture, the time left, and the message being written.
 *
 * Once the chat's `closesAt` passes by [clock], the state is [ChatUiState.closed] without the
 * screen reopening, and [send] does nothing. A chat that no longer exists is closed too, since a
 * TTL policy deletes chats after they close. A listener that fails, or nobody signed in, gives
 * [ChatStatus.FAILED] until [retry]. The other explorer's profile failing only leaves out their
 * name, and their picture failing only leaves it out.
 *
 * [send] clears the input at once. The message then shows as pending until the server has it, e.g.
 * offline. If the send fails, its text comes back to the input, unless something new was typed
 * meanwhile, and [ChatUiState.sendFailed] is set until [clearSendError] or the next send.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatId: String,
    private val authRepository: AuthRepository,
    private val chatRepository: DirectChatRepository,
    private val userRepository: UserRepository,
    pictureRepository: UserPictureRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  /** Bumped by [retry]: each new value restarts the listeners. */
  private val retries = MutableStateFlow(0)

  private val input = MutableStateFlow("")

  private val sendFailed = MutableStateFlow(false)

  /** The other explorer's picture, downloaded once. */
  private val pictures = ProfilePictures(viewModelScope, pictureRepository, decode)

  /** What the screen shows now; the screen observes it. */
  val uiState: StateFlow<ChatUiState> =
      combine(
              combine(authRepository.currentUserId, retries) { uid, _ -> uid }
                  .flatMapLatest { uid ->
                    // Signed out, e.g. the session ended: there is nobody to read the chat as
                    if (uid == null) flowOf(Heard(ChatStatus.FAILED))
                    else listen(uid).onStart { emit(Heard(ChatStatus.LOADING)) }
                  }
                  .onEach { heard -> pictures.load(listOfNotNull(heard.other?.pictureUrl)) },
              pictures.pictures,
              input,
              sendFailed,
          ) { heard, pictures, input, sendFailed ->
            heard.toUiState(pictures).copy(input = input, sendFailed = sendFailed)
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              ChatUiState(),
          )

  /** Replaces the message being written with [text]. */
  fun setInput(text: String) {
    input.value = text
  }

  /**
   * Sends the message being written, trimmed, and clears the input. Does nothing while the chat
   * isn't loaded or is closed, or for a blank or too long text (see [isValidMessageText]). Sending
   * again after [ChatUiState.sendFailed] is the retry.
   */
  fun send() {
    val uid = authRepository.currentUserId.value
    val text = input.value.trim()
    // The input is read where it is held: the state may not have caught up with the last keystroke
    val state = uiState.value
    if (
        uid == null ||
            state.status != ChatStatus.LOADED ||
            state.closed ||
            !isValidMessageText(text)
    ) {
      return
    }
    input.value = ""
    sendFailed.value = false
    viewModelScope.launch {
      chatRepository.send(chatId, uid, text).onFailure {
        Log.w(TAG, "Sending a message to chat $chatId failed", it)
        // Something typed meanwhile is kept: the failed text would replace it
        input.update { current -> current.ifBlank { text } }
        sendFailed.value = true
      }
    }
  }

  /** Clears [ChatUiState.sendFailed], once the screen has shown it. */
  fun clearSendError() {
    sendFailed.value = false
  }

  /** Listens again after [ChatStatus.FAILED]; does nothing otherwise. */
  fun retry() {
    if (uiState.value.status == ChatStatus.FAILED) retries.update { it + 1 }
  }

  /**
   * The chat as [uid] sees it, again at each change and each minute until it closes. A failing
   * listener, or a chat [uid] isn't a member of, gives a failed state.
   */
  private fun listen(uid: String): Flow<Heard> =
      chatRepository
          .observeChat(chatId)
          .flatMapLatest { chat ->
            combine(chatRepository.observeMessages(chatId), profileOf(chat?.otherMemberOf(uid))) {
                messages,
                other ->
              Heard(ChatStatus.LOADED, uid, chat, messages, other)
            }
          }
          .transformLatest { heard ->
            while (true) {
              val now = clock()
              emit(heard.copy(now = now))
              val closesAt = heard.chat?.closesAt ?: break
              if (now >= closesAt) break
              delay(minOf(closesAt - now, TICK_MS))
            }
          }
          // The repositories' flows throw if the backend stops a listener
          .catch {
            Log.w(TAG, "Listening to chat $chatId failed", it)
            emit(Heard(ChatStatus.FAILED))
          }

  /** The profile of [uid], or null without one. */
  private fun profileOf(uid: String?): Flow<User?> =
      if (uid == null) flowOf(null) else userRepository.observeProfiles(listOf(uid)).map { it[uid] }

  /** What was heard about the chat at [now], in epoch milliseconds, as [myUid]. */
  private data class Heard(
      val status: ChatStatus,
      val myUid: String? = null,
      val chat: DirectChat? = null,
      val messages: List<ChatMessage> = emptyList(),
      val other: User? = null,
      val now: Long = 0,
  ) {
    /** The state the screen shows, with the downloaded [pictures] keyed by location. */
    fun toUiState(pictures: Map<String, ImageBitmap>): ChatUiState {
      if (status != ChatStatus.LOADED) return ChatUiState(status = status)
      val open = chat?.takeIf { it.isOpenAt(now) }
      return ChatUiState(
          status = status,
          messages =
              messages.map {
                ChatMessageItem(it.id, it.text, it.sentAt, it.senderUid == myUid, it.pendingWrite)
              },
          otherName = other?.displayName?.ifBlank { null },
          otherPicture = other?.pictureUrl?.let(pictures::get),
          timeLeft = open?.let { (it.closesAt - now).milliseconds } ?: Duration.ZERO,
          closesAt = chat?.closesAt,
          closed = open == null,
      )
    }
  }

  companion object {
    private const val TAG = "ChatViewModel"

    /** Builds the ViewModel of the chat [chatId] on the app's repositories. */
    fun factory(chatId: String): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        ChatViewModel(
            chatId,
            AuthRepositoryProvider.repository,
            DirectChatRepositoryProvider.repository,
            UserRepositoryProvider.repository,
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
        )
      }
    }

    /** How long the listeners outlive the screen, so a quick rotation doesn't restart them. */
    private const val STOP_TIMEOUT_MS = 5_000L

    /** How often the time left is refreshed while the chat is open. */
    private val TICK_MS = 1.minutes.inWholeMilliseconds
  }
}
