// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.picture

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The pictures a screen shows, downloaded in its ViewModel: the profile pictures of the explorers,
 * members and venues it lists, and on the quest details the party's proof photo, with its own
 * [download] and full-size [decode], so the name is older than that use.
 *
 * Each is fetched by [download] once, in [scope], and decoded by [decode]; until then, or if that
 * fails, the screen shows initials or a placeholder. A failed download is forgotten, so the next
 * [load] tries again, as downloads mostly fail for a passing reason such as no network. Without
 * [download], nothing is downloaded. Not thread-safe: call [load] from [scope]'s thread, as a
 * ViewModel does.
 */
internal class ProfilePictures(
    private val scope: CoroutineScope,
    private val download: (suspend (String) -> Result<ByteArray>)?,
    private val decode: suspend (ByteArray) -> ImageBitmap?,
) {
  /** Profile pictures downloaded through [repository], decoded as avatars by default. */
  constructor(
      scope: CoroutineScope,
      repository: UserPictureRepository?,
      decode: suspend (ByteArray) -> ImageBitmap? = { decodeAvatar(it) },
  ) : this(scope, repository?.let { it::download }, decode)

  private val mutablePictures = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())

  /** The pictures downloaded so far, keyed by their location. */
  val pictures: StateFlow<Map<String, ImageBitmap>> = mutablePictures.asStateFlow()

  private val mutableFailed = MutableStateFlow<Set<String>>(emptySet())

  /** The locations whose last download failed or wasn't an image, until [load] tries again. */
  val failed: StateFlow<Set<String>> = mutableFailed.asStateFlow()

  /** The locations downloaded or being downloaded, so each is fetched once. */
  private val requested = HashSet<String>()

  /** Downloads each picture of [locations] that isn't downloaded or being downloaded yet. */
  fun load(locations: Collection<String>) {
    val download = download ?: return
    for (location in locations) {
      if (!requested.add(location)) continue
      mutableFailed.update { it - location }
      scope.launch {
        download(location)
            .mapCatching { checkNotNull(decode(it)) { "Not an image" } }
            .onSuccess { picture -> mutablePictures.update { it + (location to picture) } }
            .onFailure {
              requested.remove(location)
              mutableFailed.update { it + location }
              Log.w(TAG, "Showing the picture $location failed", it)
            }
      }
    }
  }

  /**
   * The picture at each location [locations] gives: null without a location, until its picture
   * arrives, or if its download failed. Each emission loads its location, so a failed download is
   * tried again the next time [locations] emits, e.g. when the phone is back online.
   */
  fun pictureAt(locations: Flow<String?>): StateFlow<ImageBitmap?> {
    val loading = locations.onEach { location -> location?.let { load(listOf(it)) } }
    return combine(loading, pictures) { location, loaded -> location?.let(loaded::get) }
        .stateIn(scope, SharingStarted.Eagerly, null)
  }

  private companion object {
    const val TAG = "ProfilePictures"
  }
}
