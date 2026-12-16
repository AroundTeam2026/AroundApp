// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.ui.PictureUpload
import com.github.aroundteam2026.aroundapp.ui.observeOffline
import com.github.aroundteam2026.aroundapp.ui.observeOnlineNow
import com.github.aroundteam2026.aroundapp.ui.picture.PROFILE_AVATAR_EDGE_PX
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether an Explorer can enter home or must finish their profile first. */
enum class ProfileSetupDestination {
  LOADING,
  SETUP,
  HOME,
  ERROR,
}

/**
 * The profile form, at setup and when editing. The picked picture survives activity recreation.
 *
 * @property name The display name, as typed.
 * @property photo The picture just picked, not saved yet, or null.
 * @property removePhoto Whether the explorer chose to remove their saved picture.
 * @property saving Whether the profile is being saved, which locks the form.
 * @property error Why the form can't be saved yet, or null.
 */
data class ProfileSetupFormState(
    val name: String = "",
    val photo: Uri? = null,
    val removePhoto: Boolean = false,
    val saving: Boolean = false,
    val error: ProfileSetupError? = null,
)

/** Why the form can't be saved yet, shown under the name field. */
enum class ProfileSetupError {
  NAME_REQUIRED,
  NAME_TOO_LONG,
  SAVE_FAILED,
}

/**
 * Saves the name and optional picture through repository interfaces, then observes the saved name.
 * Saving needs a connection, for the picture's upload and the profile's server write, so it waits
 * while [offline]. The saved picture is downloaded through [pictures] and decoded by
 * [decodePicture], for the profile and the edit form to show.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSetupViewModel(
    private val uid: String,
    private val users: UserRepository,
    pictures: UserPictureRepository,
    connectivity: ConnectivityRepository,
    decodePicture: suspend (ByteArray) -> ImageBitmap? = {
      decodeAvatar(it, PROFILE_AVATAR_EDGE_PX)
    },
) : ViewModel() {
  /** Whether the phone is offline, so saving is unavailable; brief disconnects are ignored. */
  val offline: StateFlow<Boolean> =
      connectivity.observeOffline(TAG).stateIn(viewModelScope, SharingStarted.Eagerly, false)

  /** Whether the phone is online now: the screen says it isn't a moment later. */
  private val online = connectivity.observeOnlineNow(viewModelScope, TAG)

  private val retries = MutableStateFlow(0)
  private val _profile = MutableStateFlow<User?>(null)

  /** The saved profile as last read, or null while loading or after a load error. */
  val profile: StateFlow<User?> = _profile.asStateFlow()
  private val _editing = MutableStateFlow(false)

  /** Whether the edit form is open over the Profile tab. */
  val editing: StateFlow<Boolean> = _editing.asStateFlow()

  /**
   * Where the gate goes: [ProfileSetupDestination.ERROR] if the profile can't be read or is
   * missing.
   */
  val destination: StateFlow<ProfileSetupDestination> =
      retries
          .flatMapLatest {
            users
                .observeUser(uid)
                .map { profile ->
                  _profile.value = profile
                  when {
                    profile == null -> ProfileSetupDestination.ERROR
                    profile.displayName.isBlank() -> ProfileSetupDestination.SETUP
                    else -> ProfileSetupDestination.HOME
                  }
                }
                .catch {
                  _profile.value = null
                  emit(ProfileSetupDestination.ERROR)
                }
          }
          .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileSetupDestination.LOADING)

  private val _form = MutableStateFlow(ProfileSetupFormState())
  /** The form's name, picture, saving flag and error. */
  val form: StateFlow<ProfileSetupFormState> = _form.asStateFlow()
  private val upload = PictureUpload(pictures)
  private val savedPictures = ProfilePictures(viewModelScope, pictures, decodePicture)

  /**
   * The saved picture, or null without one, while it downloads, or if its download failed. A failed
   * download is tried again once the phone is back online.
   */
  val picture: StateFlow<ImageBitmap?> =
      savedPictures.pictureAt(combine(profile, offline) { user, _ -> user?.pictureUrl })

  /** Edits the name and clears the error; ignored while saving. */
  fun setName(name: String) {
    _form.update { if (it.saving) it else it.copy(name = name, error = null) }
  }

  /** Picks a new picture, or none, to upload on the next save; ignored while saving. */
  fun setPhoto(photo: Uri?) {
    _form.update {
      if (it.saving) it else it.copy(photo = photo, removePhoto = false, error = null)
    }
  }

  /** Marks the picture for removal on the next save; ignored while saving. */
  fun removePhoto() {
    _form.update { if (it.saving) it else it.copy(photo = null, removePhoto = true, error = null) }
  }

  /** Opens the edit form with the saved name; only once the profile is complete. */
  fun startEditing() {
    val saved = profile.value ?: return
    if (destination.value != ProfileSetupDestination.HOME) return
    _form.value = ProfileSetupFormState(name = saved.displayName)
    _editing.value = true
  }

  /** Closes the edit form and drops the draft; ignored while saving. */
  fun cancelEditing() {
    if (!form.value.saving) _editing.value = false
  }

  /** Reads the profile again after a load error. */
  fun retry() {
    retries.update { it + 1 }
  }

  /**
   * A second tap cannot start another upload or profile write while the first save is pending. Does
   * nothing while [offline].
   */
  fun save() {
    val current = form.value
    val isEditing = editing.value
    if (
        current.saving ||
            !online.value ||
            (destination.value != ProfileSetupDestination.SETUP && !isEditing)
    )
        return
    val name = current.name.trim()
    val validation =
        when {
          name.isEmpty() -> ProfileSetupError.NAME_REQUIRED
          name.length > MAX_NAME_LENGTH -> ProfileSetupError.NAME_TOO_LONG
          else -> null
        }
    if (validation != null) {
      _form.update { it.copy(error = validation) }
      return
    }
    _form.update { it.copy(saving = true, error = null) }
    viewModelScope.launch {
      try {
        val location =
            upload.locationOf(uid, current.photo, current.removePhoto, profile.value?.pictureUrl)
        users.updateProfile(uid, name, location).getOrThrow()
        _profile.update { it?.copy(displayName = name, pictureUrl = location) }
        if (isEditing) _editing.value = false
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        _form.update { it.copy(error = ProfileSetupError.SAVE_FAILED) }
      } finally {
        _form.update { it.copy(saving = false) }
      }
    }
  }

  companion object {
    const val MAX_NAME_LENGTH = 100
    private const val TAG = "ProfileSetup"

    /** Builds the profile setup of the explorer [uid] on the [container]'s repositories. */
    fun factory(container: AppContainer, uid: String): ViewModelProvider.Factory =
        viewModelFactory {
          initializer {
            ProfileSetupViewModel(
                uid,
                container.users,
                container.userPictures,
                container.connectivity,
            )
          }
        }
  }
}
