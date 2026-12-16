// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.photo.PhotoFiles
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.FullScreenColumn
import com.github.aroundteam2026.aroundapp.ui.OfflineHint
import com.github.aroundteam2026.aroundapp.ui.ProfilePhoto
import com.github.aroundteam2026.aroundapp.ui.navigation.ProfileError
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButtonLabel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.CompactButton
import com.github.aroundteam2026.aroundapp.ui.theme.aroundFieldColors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * Holds Explorer home until the signed-in account has a saved display name.
 *
 * @param onSignOut The way back to sign-in: from the setup form's back arrow and system back, and
 *   from the load-error state, when the profile can't be read.
 * @param home Explorer home, given the profile's ViewModel so the Profile tab can edit it.
 */
@Composable
fun ExplorerProfileSetupGate(
    uid: String,
    users: UserRepository,
    pictures: UserPictureRepository,
    connectivity: ConnectivityRepository,
    onSignOut: () -> Unit,
    home: @Composable (ProfileSetupViewModel) -> Unit,
) {
  val model: ProfileSetupViewModel =
      viewModel(
          key = "profile-setup-$uid",
          factory = ProfileSetupViewModel.factory(uid, users, pictures, connectivity),
      )
  val destination by model.destination.collectAsStateWithLifecycle()
  when (destination) {
    ProfileSetupDestination.LOADING ->
        Box(
            Modifier.fillMaxSize().testTag(C.Tag.PROFILE_SETUP_LOADING),
            contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
    ProfileSetupDestination.SETUP -> ProfileForm(model, onBack = onSignOut)
    ProfileSetupDestination.HOME -> home(model)
    // The same message, retry and sign-out as a failed role read: a missing profile can't be fixed
    // by retrying, so signing out must stay possible
    ProfileSetupDestination.ERROR -> ProfileError(model::retry, onSignOut)
  }
}

/**
 * The shared setup and edit form from the light and dark Sprint 5 frames. It fills the screen, with
 * the button at the bottom, and scrolls when it doesn't fit, as in landscape or above the keyboard.
 *
 * @param onBack Called from the back arrow, and at setup from system back too, unless the profile
 *   is saving. When editing, the dialog the form is drawn in handles system back itself.
 */
@Composable
internal fun ProfileForm(
    model: ProfileSetupViewModel,
    editing: Boolean = false,
    onBack: () -> Unit,
) {
  val form by model.form.collectAsStateWithLifecycle()
  val profile by model.profile.collectAsStateWithLifecycle()
  val offline by model.offline.collectAsStateWithLifecycle()
  val savedPictureBitmap by model.picture.collectAsStateWithLifecycle()
  val picker = rememberPicturePicker(form.photo, model::setPhoto)
  // Without it, system back at setup closed the app and left the user signed in (#997). While
  // saving, it still takes back, so the app doesn't close mid-save
  if (!editing) BackHandler { if (!form.saving) onBack() }

  // Scrolls inside the safe area, which leaves out the keyboard, so the name field and the button
  // stay reachable in landscape and with the keyboard open (#898)
  FullScreenColumn(
      top = AroundSpacing.ScreenTop,
      modifier = Modifier.testTag(C.Tag.PROFILE_SETUP_SCREEN),
      scrolls = true,
  ) {
    FormHeader(editing, backEnabled = !form.saving, onBack)
    Spacer(Modifier.height(AroundSpacing.SetupGap))
    val savedPictureUrl = profile?.pictureUrl?.takeIf { editing && !form.removePhoto }
    PictureRow(
        avatar = {
          ProfileAvatar(
              savedPictureBitmap.takeIf { savedPictureUrl != null },
              form.photo,
              Modifier.testTag(C.Tag.PICTURE_AVATAR),
          )
        },
        labels = PHOTO_LABELS,
        editing = editing,
        hasPicture = form.photo != null || savedPictureUrl != null,
        saving = form.saving,
        picker = picker,
        onRemove = model::removePhoto,
    )
    Spacer(Modifier.height(AroundSpacing.ExtraLarge))
    // The label is a separate Text, so TalkBack gets it as the field's name
    val nameLabel = stringResource(R.string.profile_setup_name)
    Text(
        nameLabel,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(Modifier.height(AroundSpacing.Small))
    OutlinedTextField(
        value = form.name,
        onValueChange = model::setName,
        placeholder = { Text(stringResource(R.string.profile_setup_name_hint)) },
        singleLine = true,
        enabled = !form.saving,
        isError =
            form.error == ProfileSetupError.NAME_REQUIRED ||
                form.error == ProfileSetupError.NAME_TOO_LONG,
        colors = aroundFieldColors(),
        shape = AroundShapes.extraSmall,
        modifier =
            Modifier.fillMaxWidth().testTag(C.Tag.PROFILE_SETUP_NAME).semantics {
              contentDescription = nameLabel
            },
    )
    errorTextOf(form.error, editing, picker.failed)?.let { errorText ->
      Spacer(Modifier.height(AroundSpacing.Small))
      Text(
          errorText,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag(C.Tag.PROFILE_SETUP_ERROR),
      )
    }
    // The button sits at the bottom, and keeps this gap above it once the form scrolls
    Spacer(Modifier.height(AroundSpacing.ExtraLarge))
    Spacer(Modifier.weight(1f))
    // Uploading the picture and saving the profile both need the server
    if (offline) {
      OfflineHint(R.string.offline_profile_needs_connection)
      Spacer(Modifier.height(AroundSpacing.Medium))
    }
    AroundButton(
        stringResource(continueLabelOf(form.saving, editing)),
        onClick = model::save,
        enabled = !form.saving && !picker.preparing && !offline,
        modifier = Modifier.testTag(C.Tag.PROFILE_SETUP_CONTINUE),
    )
  }
}

/**
 * The title and copy of the form, with a back arrow above them: to the profile when [editing], to
 * sign-in at setup.
 */
@Composable
private fun FormHeader(editing: Boolean, backEnabled: Boolean, onBack: () -> Unit) {
  IconButton(
      onClick = onBack,
      enabled = backEnabled,
      modifier = Modifier.testTag(C.Tag.PROFILE_FORM_BACK),
  ) {
    Icon(
        painterResource(R.drawable.ic_chevron_left),
        stringResource(if (editing) R.string.profile_edit_back else R.string.profile_setup_back),
    )
  }
  Spacer(Modifier.height(TITLE_GAP))
  Text(
      stringResource(if (editing) R.string.profile_edit_title else R.string.profile_setup_title),
      style = AroundTextStyles.SetupTitle,
      color = MaterialTheme.colorScheme.onBackground,
  )
  Spacer(Modifier.height(AroundSpacing.Small))
  Text(
      stringResource(
          if (editing) R.string.profile_edit_description else R.string.profile_setup_description
      ),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/**
 * The words of a [PictureRow]: an explorer adds a "photo", a venue a "picture".
 *
 * @property add The pick button's label while there is nothing to replace, at setup.
 * @property change The pick button's label when editing.
 * @property remove The label of the button that removes the picture, when editing.
 * @property optional The hint under the pick button at setup.
 */
internal data class PictureLabels(
    @StringRes val add: Int,
    @StringRes val change: Int,
    @StringRes val remove: Int,
    @StringRes val optional: Int,
)

/**
 * Picks a picture from the gallery and prepares a small copy of it to upload.
 *
 * @property preparing Whether a picked picture is being shrunk, so picking or saving must wait.
 * @property failed Whether the last picked picture couldn't be read, to say so under the form.
 * @property launch Opens the gallery.
 */
internal class PicturePicker(val preparing: Boolean, val failed: Boolean, val launch: () -> Unit)

/**
 * A [PicturePicker] that passes each prepared copy to [onPicked], then discards [current], the copy
 * it replaces. The copies stay in the cache, which the system clears, since they're uploaded at
 * once.
 */
@Composable
internal fun rememberPicturePicker(current: Uri?, onPicked: (Uri) -> Unit): PicturePicker {
  val context = LocalContext.current.applicationContext
  val photos = remember(context) { PhotoFiles(context, root = context.cacheDir) }
  val scope = rememberCoroutineScope()
  var preparing by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  val launcher =
      rememberLauncherForActivityResult(PickVisualMedia()) { source: Uri? ->
        if (source != null) {
          preparing = true
          failed = false
          scope.launch {
            try {
              val prepared = photos.shrink(source)
              current?.let { photos.discard(it) }
              onPicked(prepared)
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              failed = true
            } finally {
              preparing = false
            }
          }
        }
      }
  return PicturePicker(preparing, failed) {
    launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
  }
}

/**
 * The [avatar] beside the picture's actions, shared by the explorer's and the venue's forms: a
 * button to add one, or to change it once there is one or when [editing], and, while [hasPicture],
 * one to remove it, at setup too (#999). At setup without a picture, a hint says it is optional.
 * [saving] locks both buttons.
 */
@Composable
internal fun PictureRow(
    avatar: @Composable () -> Unit,
    labels: PictureLabels,
    editing: Boolean,
    hasPicture: Boolean,
    saving: Boolean,
    picker: PicturePicker,
    onRemove: () -> Unit,
) {
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    avatar()
    Column(verticalArrangement = Arrangement.spacedBy(PHOTO_ACTIONS_GAP)) {
      // 44 dp, as in Figma, rather than Material's 48 dp touch target, until its label wraps
      CompactButton {
        OutlinedButton(
            onClick = picker.launch,
            enabled = !saving && !picker.preparing,
            shape = AroundShapes.medium,
            border = BorderStroke(PHOTO_BUTTON_BORDER, MaterialTheme.colorScheme.primary),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = AroundTheme.colors.accentText,
                ),
            modifier = Modifier.heightIn(min = PHOTO_BUTTON_HEIGHT).testTag(C.Tag.PICTURE_PICK),
        ) {
          AroundButtonLabel(
              stringResource(if (editing || hasPicture) labels.change else labels.add)
          )
        }
      }
      when {
        hasPicture ->
            TextButton(
                onClick = onRemove,
                enabled = !saving,
                modifier = Modifier.testTag(C.Tag.PICTURE_REMOVE),
            ) {
              Text(stringResource(labels.remove), color = MaterialTheme.colorScheme.error)
            }
        !editing ->
            Text(
                stringResource(labels.optional),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
      }
    }
  }
}

/**
 * The message under the name field for [error], or for a photo that couldn't be prepared. The name
 * limit comes from [ProfileSetupViewModel.MAX_NAME_LENGTH], so the message follows it.
 */
@Composable
internal fun errorTextOf(
    error: ProfileSetupError?,
    editing: Boolean,
    photoError: Boolean,
): String? =
    when (error) {
      ProfileSetupError.NAME_REQUIRED -> stringResource(R.string.profile_setup_name_required)
      ProfileSetupError.NAME_TOO_LONG ->
          pluralStringResource(
              R.plurals.profile_setup_name_too_long,
              ProfileSetupViewModel.MAX_NAME_LENGTH,
              ProfileSetupViewModel.MAX_NAME_LENGTH,
          )
      ProfileSetupError.SAVE_FAILED ->
          stringResource(
              if (editing) R.string.profile_edit_save_failed else R.string.profile_setup_save_failed
          )
      null -> if (photoError) stringResource(R.string.profile_setup_photo_failed) else null
    }

/** The label of the form's main button. */
@StringRes
internal fun continueLabelOf(saving: Boolean, editing: Boolean): Int =
    when {
      saving -> R.string.profile_setup_saving
      editing -> R.string.profile_edit_save
      else -> R.string.profile_setup_continue
    }

/**
 * Shows [photo], a picture just picked, or else [picture], the saved one its ViewModel loaded, with
 * the same fallback for both: [fallbackIcon] on the primary container.
 */
@Composable
internal fun ProfileAvatar(
    picture: ImageBitmap?,
    photo: Uri?,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackIcon: Int = R.drawable.ic_profile,
) {
  val context = LocalContext.current.applicationContext
  // Uploaded at once, so its copies stay in the cache, which the system clears
  val photos = remember(context) { PhotoFiles(context, root = context.cacheDir) }
  val picked by
      produceState<ImageBitmap?>(null, photo) {
        value =
            try {
              photo?.let { photos.preview(it).asImageBitmap() }
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              null
            }
      }
  val preview = if (photo != null) picked else picture
  Box(
      modifier
          .size(AVATAR_SIZE)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center,
  ) {
    if (preview != null) {
      ProfilePhoto(preview, Modifier.fillMaxSize())
    } else {
      Image(
          painterResource(fallbackIcon),
          null,
          Modifier.size(AVATAR_ICON_SIZE),
          colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
      )
    }
  }
}

// The form's own geometry, from the Figma setup and edit frames
private val TITLE_GAP = 36.dp
private val PHOTO_ACTIONS_GAP = 6.dp
/** The photo buttons' least height, as in Figma; they grow when their label wraps. */
internal val PHOTO_BUTTON_HEIGHT = 44.dp
private val PHOTO_BUTTON_BORDER = 1.5.dp
private val AVATAR_SIZE = 64.dp
private val AVATAR_ICON_SIZE = 28.dp

/** The explorer's words for their picture, a "photo". */
private val PHOTO_LABELS =
    PictureLabels(
        add = R.string.profile_setup_add_photo,
        change = R.string.profile_edit_change_photo,
        remove = R.string.profile_edit_remove_photo,
        optional = R.string.profile_setup_photo_optional,
    )
