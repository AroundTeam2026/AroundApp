// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.rememberPreciseLocationPermission
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundCorners
import com.github.aroundteam2026.aroundapp.ui.theme.AroundPillShape
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTheme
import com.github.aroundteam2026.aroundapp.ui.theme.DISABLED_ALPHA
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date

private val CARD_ELEVATION = 6.dp
private val ICON_TILE_SIZE = 40.dp
private val ICON_SIZE = 20.dp
private val SMALL_ICON_SIZE = 16.dp
private val HEADER_TEXT_GAP = 2.dp
private val OPTION_HEIGHT = 40.dp
private val OPTION_BORDER = 1.5.dp
private val PICKER_WIDTH = 328.dp

/**
 * How strongly the time picker's unselected field is tinted, as in Figma's light and dark frames.
 */
private const val LIGHT_FIELD_ALPHA = 0.12f
private const val DARK_FIELD_ALPHA = 0.16f

/** How strongly the icon tile is tinted while the explorer is visible, as in Figma. */
private const val VISIBLE_TILE_ALPHA = 0.2f

/** Options on one row, as in Figma: 30 min, 1 h and 3 h, then All day and Custom. */
private const val OPTIONS_PER_ROW = 3

/**
 * The "Meet explorers" card of [model], which it follows while on screen. A choice that shares the
 * explorer's location asks for precise location first when it is missing, and runs once granted.
 */
@Composable
fun MeetExplorersCard(model: VisibilityViewModel, modifier: Modifier = Modifier) {
  val state by model.state.collectAsStateWithLifecycle()
  // The choice waiting for precise location, run when it is granted, also after "Allow"
  val pending = remember { mutableStateOf<(() -> Unit)?>(null) }
  val permission = rememberPreciseLocationPermission {
    pending.value?.invoke()
    pending.value = null
  }
  val located = { choice: () -> Unit ->
    pending.value = choice
    permission.proceed()
  }
  MeetExplorersCard(
      state = state,
      onShow = { preset -> located { model.show(preset) } },
      onShowUntil = { time -> located { model.showUntil(time) } },
      onExtend = { located(model::extend) },
      onHide = model::hide,
      onRetry = model::retry,
      modifier = modifier,
      preciseLocationRefused = permission.refused,
      onAllowLocation = permission.request,
  )
}

/**
 * The "Meet explorers" card on the explorer's Profile: hidden, it offers
 * [VisibilityUiState.presets] and Custom, which opens a time picker for the end; visible, it says
 * until when, with "+30 min" and "Hide me". It says what is shared, and its buttons are disabled
 * offline or while a change is being sent.
 *
 * @param now The current date and time, from which the time picker starts and against which an end
 *   is today or tomorrow.
 * @param preciseLocationRefused Whether the explorer refused precise location: the card then says
 *   it is needed, with [onAllowLocation], in place of the error and its Retry.
 */
@Composable
fun MeetExplorersCard(
    state: VisibilityUiState,
    onShow: (VisibilityPreset) -> Unit,
    onShowUntil: (LocalTime) -> Unit,
    onExtend: () -> Unit,
    onHide: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    now: () -> LocalDateTime = LocalDateTime::now,
    preciseLocationRefused: Boolean = false,
    onAllowLocation: () -> Unit = {},
) {
  var picking by rememberSaveable { mutableStateOf(false) }
  val enabled = !state.offline && !state.busy
  val until = state.visibleUntil
  Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = CARD_ELEVATION),
      shape = AroundShapes.large,
      modifier = modifier.fillMaxWidth().testTag(C.Tag.VISIBILITY_CARD),
  ) {
    Column(
        Modifier.fillMaxWidth().padding(AroundSpacing.CardPadding),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.InsetPadding),
    ) {
      Header(state.loading, until, today = now().toLocalDate())
      if (!state.loading) {
        Text(
            stringResource(
                if (until == null) R.string.visibility_shared_hidden
                else R.string.visibility_shared_visible
            ),
            style = AroundTextStyles.Caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val options =
            if (until == null) {
              state.presets.map { preset ->
                Option(
                    stringResource(preset.label),
                    C.Tag.VISIBILITY_PRESET_PREFIX + preset.name,
                ) {
                  onShow(preset)
                }
              } +
                  Option(
                      stringResource(R.string.visibility_custom),
                      C.Tag.VISIBILITY_CUSTOM,
                      R.drawable.ic_clock,
                  ) {
                    picking = true
                  }
            } else {
              listOf(
                  Option(
                      stringResource(
                          R.string.visibility_extend,
                          VisibilityViewModel.EXTENSION_MINUTES,
                      ),
                      C.Tag.VISIBILITY_EXTEND,
                      enabled = state.canExtend,
                      onClick = onExtend,
                  ),
                  Option(
                      stringResource(R.string.visibility_hide),
                      C.Tag.VISIBILITY_HIDE,
                      onClick = onHide,
                  ),
              )
            }
        Options(options, enabled)
      }
      if (state.offline) {
        Line(R.drawable.ic_cloud_off, R.string.offline_needs_connection, C.Tag.VISIBILITY_OFFLINE)
      }
      if (preciseLocationRefused) {
        Line(
            R.drawable.ic_info_filled,
            R.string.visibility_precise_required,
            C.Tag.VISIBILITY_PRECISE_REQUIRED,
        ) {
          AroundTextButton(
              onClick = onAllowLocation,
              modifier = Modifier.testTag(C.Tag.VISIBILITY_ALLOW_LOCATION),
              enabled = enabled,
          ) {
            Text(
                stringResource(R.string.visibility_allow_location),
                style = AroundTextStyles.FieldLabel,
            )
          }
        }
      }
      // The refused line replaces only the missing location; any other error keeps its Retry
      state.error
          ?.takeUnless { preciseLocationRefused && it == VisibilityError.NO_LOCATION }
          ?.let { error ->
            Line(R.drawable.ic_info_filled, error.message, C.Tag.VISIBILITY_ERROR) {
              AroundTextButton(
                  onClick = onRetry,
                  modifier = Modifier.testTag(C.Tag.VISIBILITY_RETRY),
                  enabled = enabled,
              ) {
                Text(stringResource(R.string.visibility_retry), style = AroundTextStyles.FieldLabel)
              }
            }
          }
    }
  }
  // Becoming visible, even without the picker's answer, ends picking, so it can't reopen later
  LaunchedEffect(until) { if (until != null) picking = false }
  if (picking && until == null) {
    EndTimePicker(
        initial = nextFullHour(now().toLocalTime()),
        enabled = enabled,
        passedToday = { it <= now().toLocalTime() },
        onDismiss = { picking = false },
        onConfirm = {
          picking = false
          onShowUntil(it)
        },
    )
  }
}

/**
 * The icon tile, the title and, once read, whether others can see the explorer. An end after
 * [today] says so, as a custom time earlier than now ends tomorrow.
 */
@Composable
private fun Header(loading: Boolean, until: Long?, today: LocalDate) {
  Row(
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.InsetPadding),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val tile =
        if (until == null) AroundTheme.colors.lavender
        else AroundColors.Tertiary.copy(alpha = VISIBLE_TILE_ALPHA)
    Box(
        Modifier.size(ICON_TILE_SIZE).background(tile, AroundCorners.InsetField),
        contentAlignment = Alignment.Center,
    ) {
      Icon(painterResource(R.drawable.ic_group_add), null, Modifier.size(ICON_SIZE))
    }
    Column(verticalArrangement = Arrangement.spacedBy(HEADER_TEXT_GAP)) {
      Text(stringResource(R.string.visibility_title), style = AroundTextStyles.RowTitle)
      if (!loading) {
        val status = Modifier.testTag(C.Tag.VISIBILITY_STATUS)
        if (until == null) {
          Text(
              stringResource(R.string.visibility_hidden),
              status,
              style = AroundTextStyles.Caption,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(until))
          val endsToday =
              Instant.ofEpochMilli(until).atZone(ZoneId.systemDefault()).toLocalDate() <= today
          Text(
              stringResource(
                  if (endsToday) R.string.visibility_visible_until
                  else R.string.visibility_visible_until_tomorrow,
                  time,
              ),
              status,
              style = AroundTextStyles.Helper,
              color = AroundTheme.colors.sage,
          )
        }
      }
    }
  }
}

/** One outlined button of the card. */
private class Option(
    val label: String,
    val tag: String,
    @DrawableRes val icon: Int? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * [options] in rows of [OPTIONS_PER_ROW] that share the width; a last option alone keeps the width
 * of one above it.
 */
@Composable
private fun Options(options: List<Option>, enabled: Boolean) {
  Column(verticalArrangement = Arrangement.spacedBy(AroundSpacing.Small)) {
    options.chunked(OPTIONS_PER_ROW).forEach { row ->
      Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
      ) {
        row.forEach { OptionButton(it, enabled && it.enabled, Modifier.weight(1f)) }
        // One spacer per missing option, so the gaps match the rows above
        if (row.size == 1 && options.size > 1) {
          repeat(OPTIONS_PER_ROW - 1) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
private fun OptionButton(option: Option, enabled: Boolean, modifier: Modifier) {
  val accent = AroundTheme.colors.accentText
  OutlinedButton(
      onClick = option.onClick,
      enabled = enabled,
      shape = AroundPillShape,
      border = BorderStroke(OPTION_BORDER, accent),
      colors =
          ButtonDefaults.outlinedButtonColors(
              contentColor = accent,
              disabledContentColor = accent,
          ),
      contentPadding = PaddingValues(horizontal = AroundSpacing.Medium),
      modifier =
          modifier
              .height(OPTION_HEIGHT)
              .alpha(if (enabled) 1f else DISABLED_ALPHA)
              .testTag(option.tag),
  ) {
    option.icon?.let {
      Icon(painterResource(it), null, Modifier.size(SMALL_ICON_SIZE))
      Spacer(Modifier.size(AroundSpacing.SegmentGap))
    }
    Text(
        option.label,
        style = AroundTextStyles.FieldLabel,
        maxLines = 1,
    )
  }
}

/** A small icon and a muted sentence across the card, with an optional action at the end. */
@Composable
private fun Line(
    @DrawableRes icon: Int,
    @StringRes text: Int,
    tag: String,
    action: (@Composable () -> Unit)? = null,
) {
  Row(
      Modifier.fillMaxWidth().testTag(tag),
      horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(icon), null, Modifier.size(SMALL_ICON_SIZE))
    Text(
        stringResource(text),
        Modifier.weight(1f),
        style = AroundTextStyles.Caption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    action?.invoke()
  }
}

/**
 * Asks when the explorer stops being visible, typed in by default as in Figma, with a switch to the
 * clock dial. It follows the phone's 12 or 24 hour setting, and warns when the time has passed
 * today, as the explorer then stays visible until it comes tomorrow.
 *
 * @param enabled Whether "Show me" can be tapped: not offline or while a change is being sent.
 * @param passedToday Whether a time of day has already passed today.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EndTimePicker(
    initial: LocalTime,
    enabled: Boolean,
    passedToday: (LocalTime) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
  val time = rememberTimePickerState(initial.hour, initial.minute)
  var typing by rememberSaveable { mutableStateOf(true) }
  val accent = AroundTheme.colors.accentText
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val colors =
      TimePickerDefaults.colors(
          timeSelectorSelectedContainerColor = AroundTheme.colors.lavender,
          timeSelectorSelectedContentColor = accent,
          timeSelectorUnselectedContainerColor =
              muted.copy(alpha = if (AroundTheme.isDark) DARK_FIELD_ALPHA else LIGHT_FIELD_ALPHA),
          timeSelectorUnselectedContentColor = MaterialTheme.colorScheme.onSurface,
      )
  Dialog(onDismissRequest = onDismiss) {
    Surface(
        shape = AroundShapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.width(PICKER_WIDTH).testTag(C.Tag.VISIBILITY_PICKER),
    ) {
      Column(
          Modifier.padding(AroundSpacing.ExtraLarge),
          verticalArrangement = Arrangement.spacedBy(AroundSpacing.SectionGap),
      ) {
        Text(
            stringResource(R.string.visibility_picker_title),
            style = AroundTextStyles.FieldLabel,
            color = muted,
        )
        // The typed field's outline takes the theme's primary colour; Figma draws it in the accent
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = accent)) {
          Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val tagged = Modifier.testTag(C.Tag.VISIBILITY_PICKER_TIME)
            if (typing) TimeInput(time, tagged, colors = colors)
            else TimePicker(time, tagged, colors = colors)
          }
        }
        Text(
            stringResource(R.string.visibility_picker_limit, MAX_PRESENCE_HOURS),
            style = AroundTextStyles.Caption,
            color = muted,
        )
        if (passedToday(LocalTime.of(time.hour, time.minute))) {
          Text(
              stringResource(R.string.visibility_picker_tomorrow),
              Modifier.testTag(C.Tag.VISIBILITY_PICKER_TOMORROW),
              style = AroundTextStyles.Helper,
              color = accent,
          )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AroundSpacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          TimePickerDialogDefaults.DisplayModeToggle(
              onDisplayModeChange = { typing = !typing },
              displayMode =
                  if (typing) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker,
          )
          Spacer(Modifier.weight(1f))
          AroundTextButton(
              onClick = onDismiss,
              modifier = Modifier.testTag(C.Tag.VISIBILITY_PICKER_CANCEL),
          ) {
            Text(
                stringResource(R.string.visibility_picker_cancel),
                style = AroundTextStyles.FieldLabel,
            )
          }
          AroundTextButton(
              onClick = { onConfirm(LocalTime.of(time.hour, time.minute)) },
              modifier = Modifier.testTag(C.Tag.VISIBILITY_PICKER_CONFIRM),
              enabled = enabled,
          ) {
            Text(
                stringResource(R.string.visibility_picker_confirm),
                style = AroundTextStyles.FieldLabel,
            )
          }
        }
      }
    }
  }
}

/** The next full hour after [time], where the picker starts. */
internal fun nextFullHour(time: LocalTime): LocalTime =
    time.truncatedTo(ChronoUnit.HOURS).plusHours(1)

private val VisibilityPreset.label: Int
  @StringRes
  get() =
      when (this) {
        VisibilityPreset.THIRTY_MINUTES -> R.string.visibility_thirty_minutes
        VisibilityPreset.ONE_HOUR -> R.string.visibility_one_hour
        VisibilityPreset.THREE_HOURS -> R.string.visibility_three_hours
        VisibilityPreset.ALL_DAY -> R.string.visibility_all_day
      }

private val VisibilityError.message: Int
  @StringRes
  get() =
      when (this) {
        VisibilityError.LOAD_FAILED -> R.string.visibility_load_failed
        VisibilityError.NO_LOCATION -> R.string.visibility_no_location
        VisibilityError.SHOW_FAILED -> R.string.visibility_show_failed
        VisibilityError.HIDE_FAILED -> R.string.visibility_hide_failed
      }
