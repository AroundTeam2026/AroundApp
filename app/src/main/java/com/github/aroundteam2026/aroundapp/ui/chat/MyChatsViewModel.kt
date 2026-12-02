// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.otherMemberOf
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * The explorer [explorerUid]'s open chats, for "My chats" (#736): the other explorer's name and
 * picture, the newest message, and the time left, newest first.
 *
 * The list follows the chats, their messages and the other explorers' profiles as they change. A
 * chat leaves it once it closes, at the next tick of [now], without reopening the screen. If the
 * chats can't be read, the state says so, and [retry] listens again.
 *
 * @param now The current time, in epoch milliseconds, re-emitted as time passes: by default every
 *   minute, which also keeps each row's time left current.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyChatsViewModel(
    private val explorerUid: String,
    private val chatRepository: DirectChatRepository,
    private val userRepository: UserRepository,
    now: Flow<Long> = everyMinute(),
) : ViewModel() {
  private val retries = MutableStateFlow(0)

  val uiState: StateFlow<MyChatsUiState> =
      retries
          .flatMapLatest { attempt ->
            combine(chatRepository.observeOpenChatsOf(explorerUid).flatMapLatest(::rowsOf), now) {
                    rows,
                    time ->
                  MyChatsUiState(
                      status = MyChatsStatus.LOADED,
                      rows = rows.filter { it.closesAt > time },
                      now = time,
                  )
                }
                // Only a retry shows loading again: the first load starts from the initial state,
                // and coming back to the screen keeps the last list while it listens again (#581)
                .onStart { if (attempt > 0) emit(MyChatsUiState(status = MyChatsStatus.LOADING)) }
                .catch {
                  Log.w(TAG, "Listening to the chats of $explorerUid failed", it)
                  emit(MyChatsUiState(status = MyChatsStatus.FAILED))
                }
          }
          .stateIn(
              viewModelScope,
              SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
              MyChatsUiState(),
          )

  /** Listens to the chats again, after they couldn't be read. */
  fun retry() {
    retries.update { it + 1 }
  }

  /** The rows of [chats], each with the other explorer's profile as it changes. */
  private fun rowsOf(chats: List<DirectChat>): Flow<List<MyChatRow>> {
    val mine = chats.filter { explorerUid in it.memberUids }
    if (mine.isEmpty()) return flowOf(emptyList())
    return combine(mine.map { chat -> rowOf(chat) }) { it.toList() }
  }

  private fun rowOf(chat: DirectChat): Flow<MyChatRow> {
    val other = chat.otherMemberOf(explorerUid)
    return combine(
        userRepository.observeUser(other),
        chatRepository.observeMessages(chat.id).map { it.lastOrNull()?.text },
    ) { user, lastMessage ->
      chat.toRow(other, user, lastMessage)
    }
  }

  private fun DirectChat.toRow(other: String, user: User?, lastMessage: String?) =
      MyChatRow(
          chatId = id,
          otherUid = other,
          otherName = user?.displayName?.takeIf { it.isNotBlank() },
          otherPictureUrl = user?.pictureUrl,
          closesAt = closesAt,
          lastMessage = lastMessage,
      )

  companion object {
    private const val TAG = "MyChatsViewModel"

    /** Builds the ViewModel of the explorer [explorerUid]'s chats on the app's repositories. */
    fun factory(explorerUid: String): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        MyChatsViewModel(
            explorerUid,
            DirectChatRepositoryProvider.repository,
            UserRepositoryProvider.repository,
        )
      }
    }

    private const val STOP_TIMEOUT_MS = 5_000L
    private const val MINUTE_MS = 60_000L

    /** The time now, then again every minute. */
    fun everyMinute(clock: () -> Long = System::currentTimeMillis): Flow<Long> = flow {
      while (true) {
        emit(clock())
        delay(MINUTE_MS)
      }
    }
  }
}
