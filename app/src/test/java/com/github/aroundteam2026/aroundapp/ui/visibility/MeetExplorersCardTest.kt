// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.visibility

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.R as M3R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.width
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.MAX_PRESENCE_HOURS
import com.github.aroundteam2026.aroundapp.model.testUsers
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileScreen
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileSetupDestination
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileSetupViewModel
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MeetExplorersCardTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** What the card asked for, in order. */
  private val calls = mutableListOf<Any>()

  /** Shows the card in [state], at [now] on [TODAY]. */
  private fun show(state: VisibilityUiState, now: LocalTime = AFTERNOON) {
    compose.setContent { AroundAppTheme { Card(state, now) } }
  }

  @Composable
  private fun Card(state: VisibilityUiState, now: LocalTime = AFTERNOON) {
    MeetExplorersCard(
        state = state,
        onShow = { calls += it },
        onShowUntil = { calls += it },
        onExtend = { calls += EXTEND },
        onHide = { calls += HIDE },
        onRetry = { calls += RETRY },
        now = { TODAY.atTime(now) },
    )
  }

  private fun tag(preset: VisibilityPreset) = C.Tag.VISIBILITY_PRESET_PREFIX + preset.name

  private fun text(@StringRes id: Int, vararg args: Any): String =
      compose.activity.getString(id, *args)

  /** Sets the phone to show times on a 24 hour clock, or a 12 hour one. */
  private fun use24HourClock(on: Boolean) {
    Settings.System.putString(
        compose.activity.contentResolver,
        Settings.System.TIME_12_24,
        if (on) "24" else "12",
    )
  }

  @Test
  fun whileLoadingItShowsOnlyItsTitle() {
    show(VisibilityUiState())

    compose.onNodeWithText(text(R.string.visibility_title)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_STATUS).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VISIBILITY_HIDE).assertDoesNotExist()
  }

  @Test
  fun hiddenItOffersEveryPresetAndCustomAndSaysWhatIsShared() {
    show(HIDDEN)

    compose.onNodeWithText(text(R.string.visibility_hidden)).assertIsDisplayed()
    compose.onNodeWithText(text(R.string.visibility_shared_hidden)).assertIsDisplayed()
    listOf(
            R.string.visibility_thirty_minutes,
            R.string.visibility_one_hour,
            R.string.visibility_three_hours,
            R.string.visibility_all_day,
            R.string.visibility_custom,
        )
        .forEach { compose.onNodeWithText(text(it)).assertIsDisplayed() }
    compose.onNodeWithTag(C.Tag.VISIBILITY_HIDE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VISIBILITY_EXTEND).assertDoesNotExist()
  }

  @Test
  fun eachPresetShowsTheExplorerForIt() {
    show(HIDDEN)

    VisibilityPreset.entries.forEach { compose.onNodeWithTag(tag(it)).performClick() }

    assertEquals(VisibilityPreset.entries, calls)
  }

  @Test
  fun fromElevenAllDayIsNotOffered() {
    show(HIDDEN.copy(presets = VisibilityPreset.entries - VisibilityPreset.ALL_DAY))

    compose.onNodeWithTag(tag(VisibilityPreset.ALL_DAY)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertIsDisplayed()
    // Custom, alone on its row, keeps the width of the options above it
    val custom = compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).getUnclippedBoundsInRoot()
    val thirty =
        compose.onNodeWithTag(tag(VisibilityPreset.THIRTY_MINUTES)).getUnclippedBoundsInRoot()
    assertEquals(thirty.width, custom.width)
  }

  @Test
  fun customOpensThePickerAtTheNextHourAndShowMeSendsThatTime() {
    show(HIDDEN, now = LocalTime.of(14, 20))

    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertIsDisplayed()
    compose.onNodeWithText(text(R.string.visibility_picker_title)).assertIsDisplayed()
    compose
        .onNodeWithText(text(R.string.visibility_picker_limit, MAX_PRESENCE_HOURS))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).performClick()
    assertEquals(listOf<Any>(LocalTime.of(15, 0)), calls)
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertDoesNotExist()
  }

  @Test
  fun theTimeTypedInThePickerIsTheEnd() {
    use24HourClock(true)
    show(HIDDEN)
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    val fields = compose.onAllNodes(hasSetTextAction())
    fields[0].performTextReplacement("18")
    fields[1].performTextReplacement("45")
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).performClick()

    assertEquals(listOf<Any>(LocalTime.of(18, 45)), calls)
  }

  @Test
  fun thePickerWarnsThatATimePassedTodayEndsTomorrow() {
    use24HourClock(true)
    show(HIDDEN, now = LocalTime.of(15, 20))
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_TOMORROW).assertDoesNotExist()

    val fields = compose.onAllNodes(hasSetTextAction())
    fields[0].performTextReplacement("15")
    fields[1].performTextReplacement("10")

    compose.onNodeWithText(text(R.string.visibility_picker_tomorrow)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).performClick()
    assertEquals(listOf<Any>(LocalTime.of(15, 10)), calls)
  }

  @Test
  fun showMeIsDisabledOfflineAndWhileSending() {
    var state by mutableStateOf(HIDDEN)
    compose.setContent { AroundAppTheme { Card(state) } }
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    state = HIDDEN.copy(offline = true)
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).assertIsNotEnabled()
    state = HIDDEN.copy(busy = true)
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).assertIsNotEnabled()
    state = HIDDEN
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CONFIRM).assertIsEnabled()
  }

  @Test
  fun cancelClosesThePickerWithoutShowingTheExplorer() {
    show(HIDDEN)
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_CANCEL).performClick()

    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertDoesNotExist()
    assertTrue(calls.isEmpty())
  }

  @Test
  fun becomingVisibleWhilePickingClosesThePickerForGood() {
    var state by mutableStateOf(HIDDEN)
    compose.setContent { AroundAppTheme { Card(state) } }
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    state = VISIBLE
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertDoesNotExist()
    state = HIDDEN

    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertDoesNotExist()
    assertTrue(calls.isEmpty())
  }

  @Test
  fun thePickerCentresTheTypedTimeFields() {
    // In 12 h the AM/PM selector fills the dialog, so only 24 h shows if the fields are centred
    use24HourClock(true)
    show(HIDDEN)
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()

    val dialog = compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).getUnclippedBoundsInRoot()
    val fields = compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER_TIME).getUnclippedBoundsInRoot()
    val leftGap = fields.left - dialog.left
    val rightGap = dialog.right - fields.right
    assertTrue("left $leftGap, right $rightGap", abs(leftGap.value - rightGap.value) <= 1f)
  }

  @Test
  fun thePickerKeepsTheClockDialAfterRotating() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent { AroundAppTheme { Card(HIDDEN) } }
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).performClick()
    compose
        .onNodeWithContentDescription(text(M3R.string.m3c_time_picker_toggle_keyboard))
        .performClick()
    compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)

    restoration.emulateSavedInstanceStateRestore()

    compose.onNodeWithTag(C.Tag.VISIBILITY_PICKER).assertIsDisplayed()
    compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
  }

  @Test
  fun thePickerStartsOnTheNextFullHour() {
    assertEquals(LocalTime.of(15, 0), nextFullHour(LocalTime.of(14, 20)))
    assertEquals(LocalTime.of(15, 0), nextFullHour(LocalTime.of(14, 0)))
    assertEquals(LocalTime.MIDNIGHT, nextFullHour(LocalTime.of(23, 30)))
  }

  @Test
  fun visibleItSaysUntilWhenOnA24HourClock() {
    use24HourClock(true)
    show(VISIBLE)

    compose
        .onNodeWithTag(C.Tag.VISIBILITY_STATUS)
        .assertTextContains(text(R.string.visibility_visible_until, "18:00"))
    compose.onNodeWithText(text(R.string.visibility_shared_visible)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertDoesNotExist()
  }

  @Test
  fun visibleItSaysUntilWhenOnA12HourClock() {
    use24HourClock(false)
    show(VISIBLE)

    compose
        .onNodeWithTag(C.Tag.VISIBILITY_STATUS)
        .assertTextContains(text(R.string.visibility_visible_until, "6:00"), substring = true)
  }

  @Test
  fun visibleUntilTomorrowSaysSo() {
    use24HourClock(true)
    show(VISIBLE.copy(visibleUntil = endAt(TODAY.plusDays(1), 15, 10)), now = LocalTime.of(15, 20))

    compose
        .onNodeWithTag(C.Tag.VISIBILITY_STATUS)
        .assertTextContains(text(R.string.visibility_visible_until_tomorrow, "15:10"))
  }

  @Test
  fun extendAndHideDoWhatTheySay() {
    show(VISIBLE)

    compose
        .onNodeWithText(text(R.string.visibility_extend, VisibilityViewModel.EXTENSION_MINUTES))
        .performClick()
    compose.onNodeWithText(text(R.string.visibility_hide)).performClick()

    assertEquals(listOf<Any>(EXTEND, HIDE), calls)
  }

  @Test
  fun extendIsDisabledWhenItWouldPassTheLimit() {
    show(VISIBLE.copy(canExtend = false))

    compose.onNodeWithTag(C.Tag.VISIBILITY_EXTEND).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_HIDE).assertIsEnabled()
  }

  @Test
  fun offlineEveryButtonIsDisabledWithTheNeedsAConnectionHint() {
    var state by mutableStateOf(HIDDEN.copy(offline = true, error = VisibilityError.SHOW_FAILED))
    compose.setContent { AroundAppTheme { Card(state) } }

    VisibilityPreset.entries.forEach { compose.onNodeWithTag(tag(it)).assertIsNotEnabled() }
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).assertIsNotEnabled()
    compose.onNodeWithText(text(R.string.offline_needs_connection)).assertIsDisplayed()

    state = VISIBLE.copy(offline = true)
    compose.onNodeWithTag(C.Tag.VISIBILITY_EXTEND).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_HIDE).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_OFFLINE).assertIsDisplayed()
  }

  @Test
  fun whileSendingTheButtonsAreDisabledWithoutTheOfflineHint() {
    show(HIDDEN.copy(busy = true))

    compose.onNodeWithTag(tag(VisibilityPreset.ONE_HOUR)).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_CUSTOM).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VISIBILITY_OFFLINE).assertDoesNotExist()
  }

  @Test
  fun whileSendingRetryIsDisabled() {
    show(HIDDEN.copy(busy = true, error = VisibilityError.SHOW_FAILED))

    compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).assertIsNotEnabled()
  }

  @Test
  fun eachErrorShowsItsMessageAndRetries() {
    val messages =
        mapOf(
            VisibilityError.LOAD_FAILED to R.string.visibility_load_failed,
            VisibilityError.NO_LOCATION to R.string.visibility_no_location,
            VisibilityError.SHOW_FAILED to R.string.visibility_show_failed,
            VisibilityError.HIDE_FAILED to R.string.visibility_hide_failed,
        )
    var state by mutableStateOf(HIDDEN)
    compose.setContent { AroundAppTheme { Card(state) } }
    compose.onNodeWithTag(C.Tag.VISIBILITY_ERROR).assertDoesNotExist()

    messages.forEach { (error, message) ->
      state = HIDDEN.copy(error = error)
      compose.onNodeWithText(text(message)).assertIsDisplayed()
      compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).performClick()
    }

    assertEquals(List(messages.size) { RETRY }, calls)
  }

  @Test
  fun refusedPreciseLocationSaysItIsNeededInPlaceOfTheErrorAndAllows() {
    compose.setContent {
      AroundAppTheme {
        MeetExplorersCard(
            state = HIDDEN.copy(error = VisibilityError.NO_LOCATION),
            onShow = {},
            onShowUntil = {},
            onExtend = {},
            onHide = {},
            onRetry = { calls += RETRY },
            preciseLocationRefused = true,
            onAllowLocation = { calls += ALLOW },
        )
      }
    }

    compose.onNodeWithText(text(R.string.visibility_precise_required)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_ERROR).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.VISIBILITY_ALLOW_LOCATION)
        .assertTextContains(text(R.string.visibility_allow_location))
        .performClick()
    assertEquals(listOf<Any>(ALLOW), calls)
  }

  @Test
  fun refusedPreciseLocationStillShowsAFailedHideAndItsRetry() {
    compose.setContent {
      AroundAppTheme {
        MeetExplorersCard(
            state = VISIBLE.copy(error = VisibilityError.HIDE_FAILED),
            onShow = {},
            onShowUntil = {},
            onExtend = {},
            onHide = {},
            onRetry = { calls += RETRY },
            preciseLocationRefused = true,
            onAllowLocation = { calls += ALLOW },
        )
      }
    }

    compose.onNodeWithTag(C.Tag.VISIBILITY_PRECISE_REQUIRED).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_ERROR).assertIsDisplayed()
    compose.onNodeWithText(text(R.string.visibility_hide_failed)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VISIBILITY_RETRY).performClick()
    assertEquals(listOf<Any>(RETRY), calls)
  }

  @Test
  fun theExplorersProfileShowsTheCardUnderTheirName() {
    val users = testUsers(VISIBILITY_TEST_UID)
    val pictures = FakeUserPictureRepository()
    val connectivity = FakeConnectivityRepository()
    val setup = ProfileSetupViewModel(VISIBILITY_TEST_UID, users, pictures, connectivity)
    val visibility =
        VisibilityViewModel(
            VISIBILITY_TEST_UID,
            FakePresenceRepository(),
            FakeLocationRepository(VISIBILITY_TEST_LOCATION),
            connectivity,
        )
    compose.setContent { AroundAppTheme { ProfileScreen({}, setup, visibility) } }
    compose.waitUntil(WAIT_MS) { setup.destination.value == ProfileSetupDestination.HOME }
    compose.waitUntil(WAIT_MS) {
      compose.onAllNodesWithTag(C.Tag.VISIBILITY_CUSTOM).fetchSemanticsNodes().isNotEmpty()
    }

    val name = compose.onNodeWithText(TEST_EXPLORER_NAME).getUnclippedBoundsInRoot()
    val card = compose.onAllNodesWithTag(C.Tag.VISIBILITY_CARD).onFirst()
    card.assertIsDisplayed()
    assertTrue(name.bottom <= card.getUnclippedBoundsInRoot().top)
    compose.onNodeWithTag(tag(VisibilityPreset.ONE_HOUR)).assertIsEnabled()
  }

  private companion object {
    const val EXTEND = "extend"
    const val HIDE = "hide"
    const val RETRY = "retry"
    const val ALLOW = "allow"
    const val WAIT_MS = 5_000L
    val AFTERNOON: LocalTime = LocalTime.of(15, 0)

    /** The day the card is shown on. */
    val TODAY: LocalDate = LocalDate.of(2026, 11, 27)

    /** [hour]:[minute] on [date], in the phone's time zone, as the card reads an end. */
    fun endAt(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val HIDDEN = VisibilityUiState(loading = false, presets = VisibilityPreset.entries)

    /** Visible until 18:00 [TODAY]. */
    val VISIBLE =
        VisibilityUiState(loading = false, visibleUntil = endAt(TODAY, 18), canExtend = true)
  }
}
