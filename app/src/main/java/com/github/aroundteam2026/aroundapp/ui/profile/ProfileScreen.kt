// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.rememberSettingsOpener
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.visibility.MeetExplorersCard
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityViewModel
import java.text.SimpleDateFormat
import java.util.Date

private val CARD_ELEVATION = 6.dp
private val CARD_PADDING = 18.dp
private val ROW_ICON_SIZE = 20.dp

/**
 * The Profile tab. With a [model], the Explorer's profile: their picture, name and join date, the
 * "Meet explorers" card when given [visibility], an action that opens the edit form, one that opens
 * their quest history when [onOpenHistory] is given, and sign-out. Without it, a sign-out-only
 * placeholder; the venue's Profile tab is `VenueProfileScreen`.
 *
 * @param onSignOut ends the current session.
 * @param model the Explorer's profile, shared with the setup gate so a save shows here at once.
 * @param visibility whether other explorers can see the explorer, for the "Meet explorers" card.
 * @param onOpenHistory opens the explorer's completed quests (#739); null hides the row.
 */
@Composable
fun ProfileScreen(
    onSignOut: () -> Unit,
    model: ProfileSetupViewModel? = null,
    visibility: VisibilityViewModel? = null,
    onOpenHistory: (() -> Unit)? = null,
) {
  if (model == null) {
    SignOutOnlyProfile(onSignOut)
  } else {
    ExplorerProfile(onSignOut, model, visibility, onOpenHistory)
  }
}

@Composable
private fun SignOutOnlyProfile(onSignOut: () -> Unit) {
  Column(
      Modifier.fillMaxSize().testTag(C.Tag.PROFILE_SCREEN).padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(stringResource(R.string.tab_profile), style = MaterialTheme.typography.headlineMedium)
    Button(onClick = onSignOut, modifier = Modifier.testTag(C.Tag.PROFILE_SIGN_OUT)) {
      Text(stringResource(R.string.auth_sign_out))
    }
  }
}

@Composable
private fun ExplorerProfile(
    onSignOut: () -> Unit,
    model: ProfileSetupViewModel,
    visibility: VisibilityViewModel?,
    onOpenHistory: (() -> Unit)?,
) {
  val user by model.profile.collectAsStateWithLifecycle()
  val editing by model.editing.collectAsStateWithLifecycle()
  val picture by model.picture.collectAsStateWithLifecycle()
  val locale = LocalConfiguration.current.locales[0]
  Column(
      Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .testTag(C.Tag.PROFILE_SCREEN)
          // The "Meet explorers" card can push the last cards below a small screen
          .verticalScroll(rememberScrollState())
          .padding(AroundSpacing.ScreenHorizontal),
      verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
  ) {
    Text(
        stringResource(R.string.tab_profile),
        style = AroundTextStyles.SetupTitle,
        color = MaterialTheme.colorScheme.onBackground,
    )
    ProfileCard {
      ProfileAvatar(picture, null)
      Column {
        Text(user?.displayName.orEmpty(), style = MaterialTheme.typography.titleLarge)
        // The month and year in the order and form this locale writes them
        val since =
            user?.createdAt?.let {
              SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale)
                  .format(Date(it))
            }
        if (since != null) {
          Text(
              stringResource(R.string.profile_explorer_since, since),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }
    visibility?.let { MeetExplorersCard(it) }
    ActionCard(
        C.Tag.PROFILE_EDIT_ACTION,
        R.drawable.ic_profile,
        R.string.profile_edit_title,
        R.string.profile_edit_subtitle,
        model::startEditing,
    )
    if (onOpenHistory != null) {
      ActionCard(
          C.Tag.PROFILE_HISTORY,
          R.drawable.ic_quests,
          R.string.history_title,
          R.string.profile_history_subtitle,
          onOpenHistory,
      )
    }
    NotificationsCard()
    SignOutCard(onSignOut)
  }
  if (editing) {
    Dialog(
        onDismissRequest = model::cancelEditing,
        // Edge to edge, as the screen under it: the form's background covers the status bar and the
        // cutout, and its safe area leaves them and the keyboard out (#898)
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
      SystemBarIconsFollowTheTheme()
      ProfileForm(model, editing = true, onBack = model::cancelEditing)
    }
  }
}

/**
 * Gives the dialog it's drawn in dark status and navigation bar icons in the light theme and light
 * ones in the dark theme, as `enableEdgeToEdge()` does for the activity. An edge-to-edge dialog's
 * window doesn't inherit that, so its icons stayed white on the light form, nearly invisible
 * (#990). Only call it inside a `Dialog`.
 */
@Composable
private fun SystemBarIconsFollowTheTheme() {
  val view = LocalView.current
  val darkIcons = !AroundTheme.isDark
  SideEffect {
    val window = (view.parent as DialogWindowProvider).window
    WindowCompat.getInsetsController(window, view).apply {
      isAppearanceLightStatusBars = darkIcons
      isAppearanceLightNavigationBars = darkIcons
    }
  }
}

/**
 * "Notifications", which opens Android's notification settings for Around, on both profiles.
 *
 * Each kind of notification is its own Android channel, so those settings already let people turn
 * one kind off; the icon at the end says the row leaves the app.
 */
@Composable
internal fun NotificationsCard() {
  val settings = rememberSettingsOpener()
  ActionCard(
      C.Tag.PROFILE_NOTIFICATIONS,
      R.drawable.ic_notifications,
      R.string.profile_notifications_title,
      R.string.profile_notifications_subtitle,
      onClick = settings::openNotificationSettings,
  ) {
    Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(ROW_ICON_SIZE))
  }
}

/**
 * A tappable profile card tagged [tag]: [icon], [title] over [subtitle], then [trailing], a chevron
 * unless given.
 */
@Composable
private fun ActionCard(
    tag: String,
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes subtitle: Int,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
) {
  ProfileCard(Modifier.testTag(tag).clickable(role = Role.Button, onClick = onClick)) {
    Icon(painterResource(icon), null, Modifier.size(ROW_ICON_SIZE))
    Column(Modifier.weight(1f)) {
      Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
      Text(
          stringResource(subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    trailing()
  }
}

/** The red "Sign out" card that ends both the explorer's and the venue's profile. */
@Composable
internal fun SignOutCard(onSignOut: () -> Unit) {
  ProfileCard(
      Modifier.testTag(C.Tag.PROFILE_SIGN_OUT).clickable(role = Role.Button, onClick = onSignOut)
  ) {
    Icon(
        painterResource(R.drawable.ic_profile_logout),
        null,
        Modifier.size(ROW_ICON_SIZE),
        tint = MaterialTheme.colorScheme.error,
    )
    Text(stringResource(R.string.auth_sign_out), color = MaterialTheme.colorScheme.error)
  }
}

/** A full-width surface card holding one row, as the profile cards in Figma. */
@Composable
internal fun ProfileCard(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = CARD_ELEVATION),
      shape = AroundShapes.large,
      modifier = modifier.fillMaxWidth(),
  ) {
    Row(
        Modifier.fillMaxWidth().padding(CARD_PADDING),
        horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
  }
}
