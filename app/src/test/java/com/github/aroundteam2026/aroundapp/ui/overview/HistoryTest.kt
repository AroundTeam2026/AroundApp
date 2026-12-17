// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.testUsers
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.chat.slotFormat
import com.github.aroundteam2026.aroundapp.ui.navigation.AroundApp
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalOpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.OpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.Routes
import com.github.aroundteam2026.aroundapp.ui.navigation.Tab
import com.github.aroundteam2026.aroundapp.ui.navigation.pressBack
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileScreen
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileSetupDestination
import com.github.aroundteam2026.aroundapp.ui.profile.ProfileSetupViewModel
import com.github.aroundteam2026.aroundapp.ui.theme.assertShowsWhole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests the quest history (#739): which rows it shows, and that the explorer's Profile opens it
 * inside the whole app and back and system back return to the Profile.
 */
@RunWith(AndroidJUnit4::class)
class HistoryTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var navController: NavHostController

  private fun text(@StringRes id: Int) = compose.activity.getString(id)

  private fun rowOf(id: String) = compose.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_$id")

  /** The explorer's real Profile, which waits for their profile to be read. */
  private fun profile(): ProfileSetupViewModel =
      ProfileSetupViewModel(EXPLORER, testUsers(EXPLORER), PICTURES, FakeConnectivityRepository())

  private fun showHistory(state: OverviewUiState, onBack: () -> Unit = {}) {
    compose.setContent {
      WithAppContainer() {
        HistoryContent(state, onBack, { _, _ -> opened++ }, onRetry = {}, clock = CLOCK)
      }
    }
  }

  private var opened = 0

  /**
   * Shows the app on the Profile tab, whose history shows [rows] and whose back arrow closes it
   * [closes] times, as a fast double tap would.
   */
  private fun launchApp(rows: List<OverviewRow> = emptyList(), closes: Int = 1) {
    val profile = profile()
    compose.setContent {
      WithAppContainer() {
        navController = rememberNavController()
        CompositionLocalProvider(LocalOpenedRoute provides openedRoute) {
          AppOnFakes(rows, closes, profile)
        }
      }
    }
    compose.onNodeWithTag(Tab.PROFILE.tabTag).performClick()
    compose.waitUntil(TIMEOUT_MS) { profile.destination.value == ProfileSetupDestination.HOME }
  }

  /** Stands in for MainActivity's: the route of a notification the test taps. */
  private val openedRoute = OpenedRoute()

  @Composable
  private fun AppOnFakes(rows: List<OverviewRow>, closes: Int, profile: ProfileSetupViewModel) {
    AroundApp(
        explorerUid = EXPLORER,
        onSignOut = {},
        navController = navController,
        overview = { onOpenQuest, onJoinParty -> OverviewOnFakes(onOpenQuest, onJoinParty) },
        profileScreen = { ProfileScreen({}, profile, onOpenHistory = it) },
        history = { close ->
          HistoryContent(
              OverviewUiState(OverviewStatus.LOADED, rows),
              { repeat(closes) { close() } },
              { _, _ -> },
              {},
              CLOCK,
          )
        },
    )
  }

  private fun openHistory() {
    compose.onNodeWithTag(C.Tag.PROFILE_HISTORY).performClick()
    compose.waitForIdle()
  }

  private fun assertBackOnProfile() {
    compose.onNodeWithTag(C.Tag.PROFILE_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.HISTORY_SCREEN).assertDoesNotExist()
  }

  // Sorted by when the quest was completed, not by its slot
  @Test
  fun onlyCompletedQuestsShowTheMostRecentlyCompletedFirst() {
    val rows =
        listOf(
            testOverviewRow(id = "waiting"),
            completed("old", completedAt = TEST_SLOT).copy(slotStart = TEST_SLOT + 2),
            testOverviewRow(id = "sent", status = OverviewRowStatus.PROOF_SENT),
            completed("new", completedAt = TEST_SLOT + 1),
        )

    assertEquals(
        listOf("new", "old"),
        OverviewUiState(OverviewStatus.LOADED, rows).completedRows.map { it.reservationId },
    )
  }

  // Two quests completed at the same time keep one order, whatever order the overview gives
  @Test
  fun questsCompletedAtTheSameTimeGoBySmallestIdFirst() {
    val rows = listOf(completed("b"), completed("a"))

    assertEquals(
        listOf("a", "b"),
        OverviewUiState(OverviewStatus.LOADED, rows).completedRows.map { it.reservationId },
    )
  }

  @Test
  fun tryAgainListensToTheReservationsAgain() {
    val party = FakePartyRepository()
    val reservations = BreakableReservations(FakeReservationRepository(party = party))
    reservations.broken = true
    val viewModel =
        OverviewViewModel(
            EXPLORER,
            reservations,
            FakeQuestRepository(),
            FakeVenueRepository(),
            party,
            FakeCompletionRepository(),
            FakeUserRepository(),
            FakeConnectivityRepository(),
            FakeProofUploadQueue(),
        )
    compose.setContent {
      WithAppContainer() { HistoryScreen(viewModel, onBack = {}, onOpenQuest = { _, _ -> }) }
    }
    compose.onNodeWithText(text(R.string.history_failed)).assertIsDisplayed()

    reservations.broken = false
    compose.onNodeWithTag(C.Tag.OVERVIEW_RETRY).performClick()

    // Loaded this time, with nothing completed
    compose.onNodeWithText(text(R.string.history_empty_title)).assertIsDisplayed()
  }

  @Test
  fun aCompletedQuestSaysOnWhichDay() {
    showHistory(OverviewUiState(OverviewStatus.LOADED, listOf(completed("done"))))

    compose.onNodeWithText(completedOnLabel()).assertIsDisplayed()
  }

  // #852: next to the slot, the day was cut off on a 360 dp phone
  @Test
  @Config(qualifiers = "en-w360dp-h720dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onA360dpPhoneACompletedCardShowsItsWholeDay() {
    showHistory(OverviewUiState(OverviewStatus.LOADED, listOf(completed("done"))))

    compose.assertShowsWhole(C.Tag.OVERVIEW_ROW_STATUS, completedOnLabel())
  }

  /** The status of a card completed on [TEST_SLOT], in capitals as the card writes it. */
  private fun completedOnLabel(): String {
    val day = slotFormat(COMPLETED_SKELETON, Locale.getDefault(), UTC).format(Date(TEST_SLOT))
    val label = compose.activity.getString(R.string.overview_status_completed_on, day)
    return label.uppercase(Locale.getDefault())
  }

  @Test
  fun aFailureSaysTheHistoryCouldntLoad() {
    showHistory(OverviewUiState(OverviewStatus.FAILED))

    compose.onNodeWithText(text(R.string.history_failed)).assertIsDisplayed()
  }

  @Test
  fun aCompletedQuestShowsAsItsCardAndOpensItsDetails() {
    showHistory(
        OverviewUiState(
            OverviewStatus.LOADED,
            listOf(completed("done"), testOverviewRow(id = "on")),
        )
    )

    rowOf("on").assertDoesNotExist()
    // Its proof was approved, so there is nothing to cancel or send again
    listOf(C.Tag.CANCEL_RESERVATION, C.Tag.OVERVIEW_SEND_NEW_PROOF).forEach {
      compose
          .onNode(
              hasTestTag(it) and hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_done")),
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
    }
    rowOf("done").assertIsDisplayed().performClick()
    assertEquals(1, opened)
  }

  // Quests still under way don't count: the history says none is completed yet
  @Test
  fun withNoCompletedQuestItSaysSo() {
    showHistory(OverviewUiState(OverviewStatus.LOADED, listOf(testOverviewRow())))

    compose.onNodeWithText(text(R.string.history_empty_title)).assertIsDisplayed()
    compose.onNodeWithText(text(R.string.history_empty_body)).assertIsDisplayed()
  }

  @Test
  fun theProfileOpensTheHistoryAndKeepsItsTabSelected() {
    launchApp(listOf(completed(testOverviewRow().reservationId)))
    openHistory()

    compose.onNodeWithText(text(R.string.history_title)).assertIsDisplayed()
    rowOf(testOverviewRow().reservationId).assertIsDisplayed()
    compose.onNodeWithTag(Tab.PROFILE.tabTag).assertIsSelected()
  }

  // #944: the "Quest completed" notification opens the history, where the quest now is
  @Test
  fun anApprovedProofsNotificationOpensTheHistoryOnTheProfileTab() {
    launchApp(listOf(completed(testOverviewRow().reservationId)))
    compose.onNodeWithTag(Tab.QUESTS.tabTag).performClick()
    compose.waitForIdle()

    compose.runOnUiThread { openedRoute.open(NotificationRoutes.HISTORY) }
    compose.waitForIdle()

    rowOf(testOverviewRow().reservationId).assertIsDisplayed()
    compose.onNodeWithTag(Tab.PROFILE.tabTag).assertIsSelected()
    assertNull(openedRoute.route)
  }

  @Test
  fun theBackArrowReturnsToTheProfile() {
    launchApp()
    openHistory()

    compose.onNodeWithTag(C.Tag.HISTORY_BACK).performClick()
    compose.waitForIdle()

    assertBackOnProfile()
  }

  // The second close of a double tap must not close the Profile below the history too
  @Test
  fun theBackArrowClosesOnlyTheHistoryEvenTwice() {
    launchApp(closes = 2)
    openHistory()

    compose.onNodeWithTag(C.Tag.HISTORY_BACK).performClick()
    compose.waitForIdle()

    assertBackOnProfile()
  }

  // A second open, as from a fast double tap, must not stack a second history to go back through
  @Test
  fun systemBackReturnsToTheProfileEvenAfterOpeningTwice() {
    launchApp()
    openHistory()
    compose.runOnUiThread { navController.navigateToHistory() }
    assertEquals(Routes.HISTORY, compose.runOnUiThread { navController.currentDestination?.route })

    compose.pressBack()

    assertBackOnProfile()
  }

  @Test
  fun withoutAnActionTheProfileHasNoHistoryRow() {
    val profile = profile()
    compose.setContent { WithAppContainer() { ProfileScreen({}, profile) } }
    compose.waitUntil(TIMEOUT_MS) { profile.destination.value == ProfileSetupDestination.HOME }

    compose.onNodeWithTag(C.Tag.PROFILE_HISTORY).assertDoesNotExist()
  }

  /** The quest of [id], whose approved proof was sent at [completedAt]. */
  private fun completed(id: String, completedAt: Long = TEST_SLOT) =
      testOverviewRow(id = id, status = OverviewRowStatus.COMPLETED).copy(completedAt = completedAt)

  private companion object {
    const val EXPLORER = "explorer"
    const val TIMEOUT_MS = 5_000L
    val PICTURES = FakeUserPictureRepository()
    val UTC: ZoneOffset = ZoneOffset.UTC
    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(TEST_SLOT), UTC)
  }
}
