// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRoutes
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.sandbox.adasBooking
import com.github.aroundteam2026.aroundapp.model.sandbox.book
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.LocalAppContainer
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.navigation.LocalOpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.OpenedRoute
import com.github.aroundteam2026.aroundapp.ui.navigation.Tab
import com.github.aroundteam2026.aroundapp.ui.navigation.VenueTab
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests [TutorialHost] in an activity, so that a tutorial goes through a real recreation. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class TutorialHostTest {
  @get:Rule val compose = createEmptyComposeRule()
  private val scenario = ActivityScenario.launch(ComponentActivity::class.java)

  @After fun tearDown() = scenario.close()

  private val real = TestAppContainer(locations = FakeLocationRepository(location = null))
  private val opened = OpenedRoute()
  private lateinit var tutorials: TutorialSessionViewModel
  private var ends = 0

  /** Shows the host in the activity, over a real app that only says [REAL_APP]. */
  private fun show(home: (@Composable (TutorialSession) -> Unit)? = null) {
    scenario.onActivity { activity ->
      activity.setContent {
        WithAppContainer(real) {
          CompositionLocalProvider(LocalOpenedRoute provides opened) {
            AroundAppTheme {
              tutorials =
                  viewModel(factory = TutorialSessionViewModel.factory(real, USER, activity))
              val content = @Composable { Text(REAL_APP) }
              if (home == null) TutorialHost(tutorials, { ends++ }, content = content)
              else TutorialHost(tutorials, { ends++ }, home, content)
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun start(tutorial: Tutorial) {
    compose.runOnIdle { tutorials.start(tutorial) }
    compose.waitForIdle()
  }

  private fun tap(tag: String) {
    compose.onNodeWithTag(tag).performClick()
    compose.waitForIdle()
  }

  private fun session() = (tutorials.state.value as TutorialSessionState.Playing).session

  /** A ViewModel a screen of the tutorial makes. */
  private class ScreenViewModel(val container: AppContainer) : ViewModel() {
    var cleared = false

    override fun onCleared() {
      cleared = true
    }
  }

  private val made = mutableListOf<ScreenViewModel>()

  /** A home that makes a [ScreenViewModel] and shows the map tab's target. */
  private val probe: @Composable (TutorialSession) -> Unit = {
    val container = LocalAppContainer.current
    val model: ScreenViewModel =
        viewModel(factory = viewModelFactory { initializer { ScreenViewModel(container) } })
    if (model !in made) made += model
    Box(Modifier.size(40.dp).tutorialTarget(TutorialTarget.MAP_TAB))
  }

  private fun flow(role: Role = Role.EXPLORER) =
      tutorial("flow", version = 2, role = role) {
        title(android.R.string.ok)
        scenario { origin, player, _ ->
          SandboxSnapshot(
              users = listOf(User(player, "Ada", role, createdAt = 0L)),
              venues = listOf(testVenue(id = player, name = "Practice Café", location = origin)),
              quests = listOf(testQuest(venueId = player, location = origin)),
          )
        }
        step(android.R.string.copy, TutorialTarget.MAP_TAB) { world.reservations.isNotEmpty() }
      }

  @Test
  fun withoutATutorialTheRealAppIsShown() {
    show()

    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.TUTORIAL_BANNER).assertDoesNotExist()
  }

  @Test
  fun aSpinnerShowsWhileThePhoneLooksForItsPosition() {
    val found = CompletableDeferred<Unit>()
    real.locations.gate = found
    show(probe)
    start(flow())

    compose.onNodeWithTag(C.Tag.TUTORIAL_LOADING).assertIsDisplayed()
    compose.onNodeWithText(REAL_APP).assertDoesNotExist()
    found.complete(Unit)
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.TUTORIAL_LOADING).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.TUTORIAL_BANNER).assertIsDisplayed()
  }

  @Test
  fun itsScreensSeeTheSandboxAndTheirViewModelsAreClearedWhenItEnds() {
    show(probe)
    start(flow())

    compose.onNodeWithText(REAL_APP).assertDoesNotExist()
    assertSame(session().container, made.single().container)
    assertNotSame(real, made.single().container)
    assertFalse(made.single().cleared)

    tap(C.Tag.TUTORIAL_LEAVE)

    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    assertTrue(made.single().cleared)
    assertEquals(1, ends)
    assertTrue(real.onboarding.done.isEmpty())
  }

  @Test
  fun itSurvivesARecreationOfTheActivity() {
    show(probe)
    start(flow())
    val before = session()

    scenario.recreate()
    show(probe)

    assertSame(before, session())
    assertFalse(made.single().cleared)
    compose.onNodeWithText("Practice · step 1 of 1").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.TUTORIAL_HIGHLIGHT).assertExists()
    assertEquals(setOf(TutorialTarget.MAP_TAB), before.visibleTargets.value)
  }

  @Test
  fun finishingItRemembersItsVersion() {
    show(probe)
    start(flow())
    compose.onNodeWithTag(C.Tag.TUTORIAL_FINISH).assertDoesNotExist()

    compose.runOnIdle { session().world.book(adasBooking(venueId = USER), USER).getOrThrow() }
    compose.onNodeWithText("Well done! Now try it for real.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.TUTORIAL_HIGHLIGHT).assertDoesNotExist()
    tap(C.Tag.TUTORIAL_FINISH)

    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    assertEquals(mapOf((USER to "flow") to 2), real.onboarding.done)
    assertEquals(1, ends)
  }

  @Test
  fun anExplorerPlaysOnTheirRealHome_andLoggingOutThereLeavesTheTutorial() {
    show()
    start(flow())

    compose.onNodeWithTag(C.Tag.APP).assertIsDisplayed()
    tap(Tab.PROFILE.tabTag)
    compose.onNodeWithText("Ada").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROFILE_SIGN_OUT).performScrollTo()
    tap(C.Tag.PROFILE_SIGN_OUT)

    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    assertEquals(1, ends)
  }

  @Test
  fun aVenuePlaysOnItsRealHome_andLoggingOutThereLeavesTheTutorial() {
    show()
    start(flow(Role.VENUE))

    compose.onNodeWithTag(C.Tag.VENUE_HOME).assertIsDisplayed()
    tap(VenueTab.PROFILE.tabTag)
    compose.onNodeWithText("Practice Café").assertIsDisplayed()
    compose.runOnIdle { session().container.auth.signOut() }

    compose.onNodeWithText(REAL_APP).assertIsDisplayed()
    assertEquals(1, ends)
  }

  @Test
  fun aNotificationTappedMeanwhileWaitsForTheRealHome() {
    show()
    start(flow())

    compose.runOnIdle { opened.open(NotificationRoutes.HISTORY) }
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.HISTORY_SCREEN).assertDoesNotExist()
    tap(C.Tag.TUTORIAL_LEAVE)

    assertEquals(NotificationRoutes.HISTORY, opened.route)
  }

  private companion object {
    const val USER = "ada"
    const val REAL_APP = "The real app"
  }
}
