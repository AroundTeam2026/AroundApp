// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.github.aroundteam2026.aroundapp.e2e.E2E_PASSWORD
import com.github.aroundteam2026.aroundapp.e2e.E2eRule
import com.github.aroundteam2026.aroundapp.e2e.closeKeyboard
import com.github.aroundteam2026.aroundapp.e2e.createAccount
import com.github.aroundteam2026.aroundapp.e2e.seedApp
import com.github.aroundteam2026.aroundapp.e2e.seedVenueAndQuest
import com.github.aroundteam2026.aroundapp.e2e.signIn
import com.github.aroundteam2026.aroundapp.e2e.signOut
import com.github.aroundteam2026.aroundapp.e2e.submitAuthForm
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.notification.AroundNotification
import com.github.aroundteam2026.aroundapp.model.notification.NotificationChannelKind
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPoster
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.screen.MainScreen
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.ui.map.awaitGoogleMap
import com.kaspersky.kaspresso.testcases.api.testcase.TestCase
import io.github.kakaocup.compose.node.element.ComposeScreen
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Where the venue seeded for a notification is: EPFL, as in the journey tests. */
private val HERE = Location(46.5191, 6.5668)

/** How Compose's test API starts its error when no app is resumed to read. */
private const val NO_COMPOSE_HIERARCHY = "No compose hierarchies found"

/** Launches the app on a device and walks through its tabs. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest : TestCase() {

  @get:Rule val e2e = E2eRule()
  private val composeTestRule = e2e.composeTestRule

  @Test
  fun opensOnQuestsAndSwitchesTabs() = run {
    composeTestRule.createAccount()
    step("Start on the Quests tab") {
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        navBar { assertIsDisplayed() }
        questsTab { assertIsSelected() }
        questsScreen { assertIsDisplayed() }
      }
    }
    step("Open the Map tab") {
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        mapTab { performClick() }
        mapTab { assertIsSelected() }
        mapScreen { assertIsDisplayed() }
      }
    }
    step("Open the Profile tab") {
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        profileTab { performClick() }
        profileTab { assertIsSelected() }
        profileScreen { assertIsDisplayed() }
      }
    }
  }

  @Test
  fun profileSignOutAllowsSigningInAgain() {
    val email = "navigation-${UUID.randomUUID()}@around.test"
    composeTestRule.createAccount(email)
    // Waits for the auth screen: sign-out first cancels the queued proofs, which Compose can't see
    composeTestRule.signOut()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.NAV_BAR).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_WELCOME_SIGN_IN).performClick()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_EMAIL).performTextInput(email)
    composeTestRule.onNodeWithTag(C.Tag.AUTH_PASSWORD).performTextInput(E2E_PASSWORD)
    composeTestRule.submitAuthForm()
    composeTestRule.waitUntil(SETUP_TIMEOUT_MS) {
      composeTestRule.onAllNodes(hasTestTag(C.Tag.NAV_BAR)).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.QUESTS_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_SCREEN).assertDoesNotExist()
  }

  @Test
  fun tappingANotificationOpensTheQuestsTab() = run {
    composeTestRule.createAccount()
    step("Leave the Quests tab for Profile") {
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        profileTab { performClick() }
        profileScreen { assertIsDisplayed() }
      }
    }
    val launched = composeTestRule.activity
    step("Tap a notification about the explorer's reservation") {
      tapNotification(
          AroundNotification(
              "Café Lumière approved your reservation",
              "Latte art · Head over and send your proof once you're there.",
              "r1",
              NotificationChannelKind.RESERVATIONS,
          )
      )
    }
    step("The open app comes back, on the Quests tab") {
      awaitScreen(C.Tag.QUESTS_SCREEN)
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        questsTab { assertIsSelected() }
        questsScreen { assertIsDisplayed() }
      }
      // #711: brought back, not started again on a cleared task
      assertEquals(emptyList<Activity>(), resumedActivitiesOtherThan(launched))
    }
  }

  // #711: the tap used to restart the app on its home, and drop the quest being written
  @Test
  fun tappingANotificationShowsTheVenuesDashboardAndKeepsAHalfFilledQuest() = run {
    val email = "notified-venue-${UUID.randomUUID()}@around.test"
    step("Seed a venue that is set up, and sign in as it") {
      runBlocking {
        seedVenueAndQuest(seedApp(), email, "Café Lumière", "Latte art", HERE, ProofType.TEXT)
      }
      composeTestRule.signIn(email, landsOn = C.Tag.VENUE_DASHBOARD_SCREEN)
    }
    step("Start a quest and leave it half-filled") {
      composeTestRule.onNodeWithTag(C.Tag.VENUE_QUESTS_TAB).performClick()
      composeTestRule.onNodeWithTag(C.Tag.VENUE_NEW_QUEST).performClick()
      composeTestRule.onNodeWithTag(C.Tag.CREATE_QUEST_TITLE).performTextInput("Sunset photo")
      composeTestRule.closeKeyboard()
    }
    val launched = composeTestRule.activity
    step("Tap a notification about a proof to review") {
      tapNotification(
          AroundNotification(
              "Proof to review: Latte art",
              "Sam sent a photo.",
              "r1",
              NotificationChannelKind.PROOFS_TO_REVIEW,
          )
      )
    }
    step("The open app shows the Dashboard") {
      awaitScreen(C.Tag.VENUE_DASHBOARD_SCREEN)
      composeTestRule.onNodeWithTag(C.Tag.VENUE_DASHBOARD_TAB).assertIsSelected()
      assertEquals(emptyList<Activity>(), resumedActivitiesOtherThan(launched))
    }
    step("Back returns to the quest as it was left") {
      Espresso.pressBack()
      composeTestRule.onNodeWithTag(C.Tag.CREATE_QUEST_TITLE).assertTextContains("Sunset photo")
    }
  }

  /** Posts [notification] as the app shows one, and taps it as the shade does. */
  private fun tapNotification(notification: AroundNotification) {
    val manager = notifications()
    manager.cancelAll()
    NotificationPoster(composeTestRule.activity).post(notification)
    // Android posts it on its own thread, so it reaches the shade a moment after post returns
    composeTestRule.waitUntil(SETUP_TIMEOUT_MS) { manager.activeNotifications.isNotEmpty() }
    manager.activeNotifications.single().notification.contentIntent.send()
  }

  private fun notifications(): NotificationManager =
      InstrumentationRegistry.getInstrumentation()
          .targetContext
          .getSystemService(NotificationManager::class.java)

  /**
   * Waits until [tag] is shown. A tap pauses the open app for a moment to hand it the new intent,
   * and a paused app has no Compose hierarchy to read, so that moment counts as "not shown yet".
   * Any other failure is rethrown, so it shows instead of a timeout.
   */
  private fun awaitScreen(tag: String) =
      composeTestRule.waitUntil(SETUP_TIMEOUT_MS) {
        try {
          composeTestRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        } catch (e: IllegalStateException) {
          if (e.message?.startsWith(NO_COMPOSE_HIERARCHY) != true) throw e
          false
        }
      }

  /**
   * Leaves no notification behind, and closes any second app a tap started when the test failed, so
   * the next test doesn't find two on screen.
   */
  @After
  fun closeNotifications() {
    notifications().cancelAll()
    val strays = resumedActivitiesOtherThan(composeTestRule.activity)
    InstrumentationRegistry.getInstrumentation().runOnMainSync { strays.forEach { it.finish() } }
  }

  @Test
  fun activityRecreationKeepsTheSession() {
    composeTestRule.createAccount()
    ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
      profileTab { performClick() }
      profileScreen { assertIsDisplayed() }
    }
    composeTestRule.activityRule.scenario.recreate()
    ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
      navBar { assertIsDisplayed() }
      profileTab { assertIsSelected() }
      profileScreen { assertIsDisplayed() }
    }
  }

  // #711: the route of the tap that started the app was shown once; showing it again on recreation
  // would undo the tab chosen since
  @Test
  fun activityRecreationDoesNotShowTheTappedRouteAgain() {
    composeTestRule.createAccount()
    ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
      profileTab { performClick() }
      profileScreen { assertIsDisplayed() }
    }
    // As if a tap on a reservation's notification had started the app: Android recreates the
    // activity with that intent
    composeTestRule.activityRule.scenario.onActivity {
      it.intent =
          Intent(it.intent).putExtra(NotificationPoster.EXTRA_ROUTE, NotificationRoutes.QUESTS)
    }
    composeTestRule.activityRule.scenario.recreate()

    composeTestRule.activityRule.scenario.onActivity {
      assertEquals(
          NotificationRoutes.QUESTS,
          it.intent.getStringExtra(NotificationPoster.EXTRA_ROUTE),
      )
    }
    ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
      profileTab { assertIsSelected() }
      profileScreen { assertIsDisplayed() }
    }
  }

  @Test
  fun activityRecreationKeepsUnsubmittedAuthFields() {
    composeTestRule.onNodeWithTag(C.Tag.AUTH_WELCOME_CREATE_ACCOUNT).performClick()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_EXPLORER_CARD).performClick()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_EMAIL).performTextInput("typing@around.test")
    composeTestRule.onNodeWithTag(C.Tag.AUTH_PASSWORD).performTextInput("123456")
    composeTestRule.onNodeWithTag(C.Tag.AUTH_CONFIRMATION).performTextInput("123456")
    composeTestRule.activityRule.scenario.recreate()
    listOf(
            C.Tag.AUTH_EMAIL to "typing@around.test",
            C.Tag.AUTH_PASSWORD to "123456",
            C.Tag.AUTH_CONFIRMATION to "123456",
        )
        .forEach { (tag, value) ->
          composeTestRule
              .onNodeWithTag(tag)
              .assert(
                  SemanticsMatcher.expectValue(
                      SemanticsProperties.InputText,
                      AnnotatedString(value),
                  )
              )
        }
  }

  @Test
  fun missingSessionShowsAuthAfterRecreation() {
    composeTestRule.onNodeWithTag(C.Tag.AUTH_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.NAV_BAR).assertDoesNotExist()
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.onNodeWithTag(C.Tag.AUTH_SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.NAV_BAR).assertDoesNotExist()
  }

  @Test
  fun theMapTabRunsAGoogleMap() = run {
    composeTestRule.createAccount()
    step("Open the Map tab") {
      ComposeScreen.onComposeScreen<MainScreen>(composeTestRule) {
        mapTab { performClick() }
        map { assertIsDisplayed() }
      }
    }
    step("The Maps SDK hands the map over, so it is set up in this build") {
      // Fails if the Maps SDK never provides the map
      composeTestRule.awaitGoogleMap()
    }
  }
}

/**
 * The activities resumed now other than [launched], such as a MainActivity a notification tap
 * started. Read on the main thread, as [ActivityLifecycleMonitorRegistry] requires.
 */
private fun resumedActivitiesOtherThan(launched: Activity): List<Activity> {
  var others = emptyList<Activity>()
  InstrumentationRegistry.getInstrumentation().runOnMainSync {
    others =
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filter {
          it !== launched
        }
  }
  return others
}
