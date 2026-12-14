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
import com.github.aroundteam2026.aroundapp.model.chat.DirectChat
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.isOpenAt
import com.github.aroundteam2026.aroundapp.model.chat.otherMemberOf
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.ui.Retries
import com.github.aroundteam2026.aroundapp.ui.everyMinute
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/**
 * The explorer [explorerUid]'s open chats for "My chats", following the chats, their newest
 * messages and the other explorers' profiles.
 *
 * A chat leaves the list at the first tick of [now] (epoch milliseconds, every minute by default)
 * after it closes. If the chats can't be read, the state says so until [retry]. While the screen
 * listens, the listed explorers' pictures are downloaded through [pictureRepository], each once,
 * and decoded by [decodePicture] into [pictures].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyChatsViewModel(
    private val explorerUid: String,
    private val chatRepository: DirectChatRepository,
    private val userRepository: UserRepository,
    pictureRepository: UserPictureRepository,
    now: Flow<Long> = everyMinute(),
    decodePicture: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
) : ViewModel() {
  private val retries = Retries()

  private val loader = ProfilePictures(viewModelScope, pictureRepository, decodePicture)

  /**
   * The other explorers' pictures downloaded so far, by url. A row whose picture is missing or
   * failed to download has none here, and shows the explorer's initials instead.
   */
  val pictures: StateFlow<Map<String, ImageBitmap>> = loader.pictures

  /** What the screen shows now; the screen observes it. */
  val uiState: StateFlow<MyChatsUiState> =
      retries
          .listening(MyChatsUiState(status = MyChatsStatus.LOADING)) {
            combine(chatRepository.observeOpenChatsOf(explorerUid).flatMapLatest(::rowsOf), now) {
                    rows,
                    time ->
                  MyChatsUiState(
                      status = MyChatsStatus.LOADED,
                      rows = rows.filter { (chat, _) -> chat.isOpenAt(time) }.map { it.second },
                      now = time,
                  )
                }
                .onEach { state -> loader.load(state.rows.mapNotNull { it.otherPictureUrl }) }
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
  fun retry() = retries.retry()

  /** Each of [chats] with its row, which follows the other explorer's profile as it changes. */
  private fun rowsOf(chats: List<DirectChat>): Flow<List<Pair<DirectChat, MyChatRow>>> {
    val mine = chats.filter { explorerUid in it.memberUids }
    if (mine.isEmpty()) return flowOf(emptyList())
    return combine(mine.map { chat -> rowOf(chat) }) { it.toList() }
  }

  /**
   * [chat] and its row. A row whose profile or messages can't be read shows without them, rather
   * than failing the whole list: the rules refuse the messages of a chat the TTL just deleted.
   */
  private fun rowOf(chat: DirectChat): Flow<Pair<DirectChat, MyChatRow>> {
    val other = chat.otherMemberOf(explorerUid)
    return combine(
        userRepository.observeUser(other).orNull("the profile of $other"),
        chatRepository.observeMessages(chat.id).map { it.lastOrNull()?.text }.orNull(chat.id),
    ) { user, lastMessage ->
      chat to chat.toRow(other, user, lastMessage)
    }
  }

  /** This flow, then null once it fails reading [what]. */
  private fun <T : Any> Flow<T?>.orNull(what: String): Flow<T?> = catch {
    Log.w(TAG, "Reading $what failed", it)
    emit(null)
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
            UserPictureRepositoryProvider.repository(this[APPLICATION_KEY]!!),
        )
      }
    }

    private const val STOP_TIMEOUT_MS = 5_000L
  }
}

/** Where loading the explorer's chats stands. */
enum class MyChatsStatus {
  LOADING,
  LOADED,
  /** The chats couldn't be read, e.g. offline with nothing cached: the screen offers a retry. */
  FAILED,
}

/**
 * One open chat in "My chats", as the FF.1 frames show it.
 *
 * @property chatId The chat's id.
 * @property otherUid The other explorer's uid.
 * @property otherName Their name, or null while unknown or blank.
 * @property otherPictureUrl Where their picture is stored, or null without one.
 * @property closesAt When the chat closes, in epoch milliseconds.
 * @property lastMessage The newest message's text, or null while there is none.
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
 * @property status Where loading the chats stands.
 * @property rows The chats still open at [now].
 * @property now When the list was worked out, in epoch milliseconds; each row's time left counts
 *   from it.
 */
data class MyChatsUiState(
    val status: MyChatsStatus = MyChatsStatus.LOADING,
    val rows: List<MyChatRow> = emptyList(),
    val now: Long = 0L,
)
