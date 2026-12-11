// Co-authored-by: OpenAI Codex
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venue

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueLimits
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.PictureUpload
import com.github.aroundteam2026.aroundapp.ui.picture.PROFILE_AVATAR_EDGE_PX
import com.github.aroundteam2026.aroundapp.ui.picture.ProfilePictures
import com.github.aroundteam2026.aroundapp.ui.picture.decodeAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Why the form can't move on to the location, as the screen says under the name. */
enum class VenueInitializationError {
  /** The name is blank once trimmed. */
  EMPTY_NAME,
  /** The name is longer than [VenueLimits.MAX_NAME_LENGTH] once trimmed. */
  NAME_TOO_LONG,
  /** No account is signed in, so there is no venue to save. */
  SIGN_IN_REQUIRED,
  /** Reading the venue at start, or saving it or its picture, failed; submitting again retries. */
  SAVE_FAILED,
}

/**
 * What the venue's name and picture form shows.
 *
 * @property businessName The name in the field.
 * @property isSaving Whether [VenueInitializationViewModel.submit] is saving the venue and its
 *   picture.
 * @property error Why the last submit, or reading the venue at start, failed; null otherwise.
 * @property venueId The saved venue's id once a submit succeeded, until
 *   [VenueInitializationViewModel.onLocationNavigationHandled]: it tells the screen to move on to
 *   the location.
 * @property isLoading Whether the venue is still being read at start.
 * @property hasVenue Whether the signed-in account already has a venue. Setting it up then keeps
 *   its name, which can only change while [editing].
 * @property editing Whether an existing venue is editing its details, rather than setting it up.
 * @property photo The picture picked to upload on the next save, or null for none.
 * @property removePhoto Whether the saved picture is to be removed on the next save.
 * @property savedPicture Where the venue's saved picture is stored, or null without one.
 */
data class VenueInitializationUiState(
    val businessName: String = "",
    val isSaving: Boolean = false,
    val error: VenueInitializationError? = null,
    val venueId: String? = null,
    val isLoading: Boolean = false,
    val hasVenue: Boolean = false,
    val editing: Boolean = false,
    val photo: Uri? = null,
    val removePhoto: Boolean = false,
    val savedPicture: String? = null,
) {
  /** Whether the form can be changed and submitted: not loading, saving or moving on. */
  val canContinue: Boolean
    get() = !isLoading && !isSaving && venueId == null

  /** Whether the name can be typed: as [canContinue], while [editing] or before a venue exists. */
  val canEditName: Boolean
    get() = canContinue && (editing || !hasVenue)
}

/**
 * Creates the signed-in venue's profile once, before its location is configured. With [editing],
 * the venue edits its details from its profile instead: the name stays editable and is saved with
 * [VenueRepository.setName] before moving on to the location.
 *
 * Either way, the venue can pick a picture, uploaded through [pictures] on save, or remove its own;
 * the picture is then saved with [VenueRepository.setPicture], once the venue exists. The saved
 * picture is downloaded through [pictures] and decoded by [decodePicture], for the form to show. A
 * new venue is created at [currentTimeMillis], with no location yet and the default radius.
 */
class VenueInitializationViewModel(
    private val authRepository: AuthRepository,
    private val venueRepository: VenueRepository,
    pictures: UserPictureRepository,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
    editing: Boolean = false,
    decodePicture: suspend (ByteArray) -> ImageBitmap? = {
      decodeAvatar(it, PROFILE_AVATAR_EDGE_PX)
    },
) : ViewModel() {
  private val mutableUiState =
      MutableStateFlow(VenueInitializationUiState(isLoading = true, editing = editing))

  /** The name as loaded, so editing skips the write when it's unchanged. */
  private var loadedName: String? = null

  /** Uploads the picked picture, once even when a save is retried. */
  private val upload = PictureUpload(pictures)

  /** What the form shows now; the screen observes it. */
  val uiState = mutableUiState.asStateFlow()

  /** The saved picture, downloaded for the form. */
  private val savedPictures = ProfilePictures(viewModelScope, pictures, decodePicture)

  /** The saved picture, or null without one, while it downloads, or if its download failed. */
  val picture: StateFlow<ImageBitmap?> =
      savedPictures.pictureAt(uiState.map { it.savedPicture }.distinctUntilChanged())

  init {
    viewModelScope.launch {
      try {
        val uid = authRepository.currentUserId.value
        val venue = if (uid.isNullOrBlank()) null else venueRepository.getVenue(uid)
        if (venue != null) {
          loadedName = venue.name
          mutableUiState.value =
              uiState.value.copy(
                  businessName = venue.name,
                  hasVenue = true,
                  savedPicture = venue.pictureUrl,
              )
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        mutableUiState.value = uiState.value.copy(error = VenueInitializationError.SAVE_FAILED)
      } finally {
        mutableUiState.value = uiState.value.copy(isLoading = false)
      }
    }
  }

  /** Consumes the navigation signal so Back from location does not immediately reopen it. */
  fun onLocationNavigationHandled() {
    mutableUiState.value = uiState.value.copy(venueId = null)
  }

  /** Sets the typed business name and clears any error, unless the name is locked. */
  fun updateBusinessName(name: String) {
    if (!uiState.value.canEditName) return
    mutableUiState.value = uiState.value.copy(businessName = name, error = null)
  }

  /** Picks a new picture to upload on the next save; ignored while the form is locked. */
  fun setPhoto(photo: Uri) {
    if (!uiState.value.canContinue) return
    mutableUiState.value = uiState.value.copy(photo = photo, removePhoto = false, error = null)
  }

  /** Marks the picture for removal on the next save; ignored while the form is locked. */
  fun removePhoto() {
    if (!uiState.value.canContinue) return
    mutableUiState.value = uiState.value.copy(photo = null, removePhoto = true, error = null)
  }

  /**
   * Validates the name, creates the venue if needed or, while editing, renames it, and saves the
   * picture; then signals location setup through [VenueInitializationUiState.venueId]. Does nothing
   * unless [VenueInitializationUiState.canContinue]. During setup, an existing venue keeps its name
   * unchecked.
   */
  fun submit() {
    val state = uiState.value
    if (!state.canContinue) return
    val name = state.businessName.trim()
    // An existing venue's name is only checked when editing; setup keeps it as it is
    val invalid = if (state.editing || !state.hasVenue) nameError(name) else null
    if (invalid != null) {
      mutableUiState.value = state.copy(error = invalid)
      return
    }
    val uid = authRepository.currentUserId.value
    if (uid.isNullOrBlank()) {
      mutableUiState.value = state.copy(error = VenueInitializationError.SIGN_IN_REQUIRED)
      return
    }

    mutableUiState.value = state.copy(isSaving = true, error = null)
    viewModelScope.launch {
      try {
        val savedName = save(uid, name, state.editing)
        val savedPicture = savePicture(uid, state)
        mutableUiState.value =
            uiState.value.copy(
                isSaving = false,
                venueId = uid,
                businessName = savedName,
                hasVenue = true,
                photo = null,
                removePhoto = false,
                savedPicture = savedPicture,
            )
      } catch (cancelled: CancellationException) {
        mutableUiState.value = uiState.value.copy(isSaving = false)
        throw cancelled
      } catch (_: Exception) {
        mutableUiState.value =
            uiState.value.copy(isSaving = false, error = VenueInitializationError.SAVE_FAILED)
      }
    }
  }

  /** Why the trimmed [name] can't be saved, or null if it can. */
  private fun nameError(name: String): VenueInitializationError? =
      when {
        name.isEmpty() -> VenueInitializationError.EMPTY_NAME
        name.length > VenueLimits.MAX_NAME_LENGTH -> VenueInitializationError.NAME_TOO_LONG
        else -> null
      }

  /**
   * Saves [name] and returns the venue's name. Editing always renames, even if the first read
   * failed, unless the name is unchanged; setup creates the venue unless it already exists.
   */
  private suspend fun save(uid: String, name: String, editing: Boolean): String {
    if (!editing) return getOrCreateVenue(uid, name).name
    if (name != loadedName) venueRepository.setName(uid, name).getOrThrow()
    return name
  }

  /**
   * Saves the picture [state] asks for and returns where the saved one is. Writes nothing when the
   * picture is unchanged, and uploads a picked one only once, even when the save is retried.
   */
  private suspend fun savePicture(uid: String, state: VenueInitializationUiState): String? {
    val saved = state.savedPicture
    val location = upload.locationOf(uid, state.photo, state.removePhoto, saved)
    if (location != saved) venueRepository.setPicture(uid, location).getOrThrow()
    return location
  }

  /**
   * The venue [uid], created with [name] if it doesn't exist yet. If another setup created it
   * first, that one is returned; otherwise a failed create throws.
   */
  private suspend fun getOrCreateVenue(uid: String, name: String): Venue {
    venueRepository.getVenue(uid)?.let {
      return it
    }
    val venue =
        Venue(
            id = uid,
            name = name,
            location = null,
            radiusMeters = VenueLimits.DEFAULT_RADIUS_METERS,
            address = null,
            createdAt = currentTimeMillis(),
        )
    val result = venueRepository.createVenue(venue)
    if (result.isSuccess) return venue
    // Another initialization may have won the atomic create in the meantime.
    return venueRepository.getVenue(uid) ?: throw result.exceptionOrNull()!!
  }
}
