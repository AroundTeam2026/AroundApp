// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.onboarding.ALICE
import com.github.aroundteam2026.aroundapp.model.onboarding.BOB
import com.github.aroundteam2026.aroundapp.model.onboarding.FakeOnboardingStore
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.HomeProbe
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialCatalog
import com.github.aroundteam2026.aroundapp.ui.tutorial.tutorial
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class OnboardingGateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val store = FakeOnboardingStore()

  private val home = HomeProbe()

  /** Back presses the gate let through, which would leave the app. */
  private var backsToTheActivity = 0

  /**
   * The gate over [home] on [store], as when [uid] reaches home, offering [catalog]'s tutorials.
   */
  private fun show(
      uid: String = ALICE,
      role: Role = Role.EXPLORER,
      store: OnboardingStore = this.store,
      catalog: TutorialCatalog = TutorialCatalog(emptyList()),
  ) {
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(
          object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
              backsToTheActivity++
            }
          }
      )
    }
    val model = OnboardingViewModel(store, uid)
    compose.setContent {
      WithAppContainer {
        AroundAppTheme { OnboardingGate(uid, role, model, catalog = catalog) { home.Content() } }
      }
    }
    compose.waitForIdle()
  }

  private fun assertPage(title: String, position: Int) {
    compose
        .onNodeWithText(title)
        .assertIsDisplayed()
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    compose
        .onNodeWithTag(C.Tag.ONBOARDING_DOTS)
        .assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                "Page $position of 3",
            )
        )
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  private fun back() {
    // Lets a page turn finish first, as a person would see it before pressing Back
    compose.waitForIdle()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
  }

  @Test
  fun nextGoesThroughTheThreePages_andGetStartedOpensHome() {
    show()

    assertPage("Find quests around you", 1)
    assertEquals(0, home.starts)
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Go with others", 2)

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Prove it and get your reward", 3)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).assertDoesNotExist()
    // Without a practice to start, none is offered
    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertEquals(1, home.starts)
    assertTrue(ALICE in store.seen)
  }

  @Test
  fun aVenueGoesThroughItsOwnThreePages() {
    show(role = Role.VENUE)

    assertPage("Post quests", 1)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Welcome the parties", 2)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Check their proof", 3)
    assertEquals(0, home.starts)
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertTrue(ALICE in store.seen)
  }

  @Test
  fun aTallPageShowsItsIconTile() {
    show()

    compose.onNodeWithTag(C.Tag.ONBOARDING_TILE).assertIsDisplayed()
    assertShownWhole("Find quests around you", "Cafés, bars and restaurants post quests.")
  }

  /** A phone in landscape, where the pages are only about 160 dp tall (#902). */
  @Test
  @Config(qualifiers = "w917dp-h340dp-land-mdpi")
  fun inLandscapeEachPageShowsItsWholeTitleAndText() {
    show()

    assertShownWhole("Find quests around you", "Cafés, bars and restaurants post quests.")
    compose.onNodeWithTag(C.Tag.ONBOARDING_TILE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertShownWhole("Go with others", "Accept a quest and share its party code")
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertShownWhole("Prove it and get your reward", "Send a photo or an answer at the venue.")
  }

  @Test
  @Config(qualifiers = "w917dp-h340dp-land-mdpi")
  fun inLandscapeEachVenuePageShowsItsWholeTitleAndText() {
    show(role = Role.VENUE)

    assertShownWhole("Post quests", "Say what a party does at your place")
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertShownWhole("Welcome the parties", "Parties book your quest.")
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertShownWhole("Check their proof", "At your place, they send a photo or an answer.")
  }

  /**
   * The page's [title] and the text starting with [body] show whole, above the dots, unscrolled.
   */
  private fun assertShownWhole(title: String, body: String) {
    compose.waitForIdle()
    val dotsTop = compose.onNodeWithTag(C.Tag.ONBOARDING_DOTS).getUnclippedBoundsInRoot().top
    for (node in
        listOf(compose.onNodeWithText(title), compose.onNodeWithText(body, substring = true))) {
      val bounds = node.assertIsDisplayed().getUnclippedBoundsInRoot()
      assertTrue("$bounds should end above the dots at $dotsTop", bounds.bottom <= dotsTop)
    }
  }

  @Test
  fun twoQuickTapsOnNextTurnTwoPages() {
    show()
    compose.mainClock.autoAdvance = false

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    // Tapped again before the first page turn is over
    compose.mainClock.advanceTimeBy(PART_OF_A_PAGE_TURN_MS)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    assertPage("Prove it and get your reward", 3)
  }

  @Test
  fun getStartedWaitsUntilTheLastPageIsFullyShown() {
    show()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    // Most of the way to the last page, but not there yet
    compose.mainClock.advanceTimeBy(MOST_OF_A_PAGE_TURN_MS)
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    assertPage("Prove it and get your reward", 3)
    assertEquals(0, home.starts)
  }

  @Test
  fun swipingTurnsThePage() {
    show()

    // Across most of the pager's width, as a thumb would
    compose.onNodeWithTag(C.Tag.ONBOARDING).performTouchInput {
      swipeLeft(startX = width * 0.9f, endX = width * 0.1f)
    }
    compose.waitForIdle()

    assertPage("Go with others", 2)
  }

  /** A catalog with a tutorial for each role. */
  private fun bothRoles() =
      TutorialCatalog(listOf(tutorialFor("v", Role.VENUE), tutorialFor("e", Role.EXPLORER)))

  /** Goes to [role]'s last page, where "Try a practice quest" starts [role]'s tutorial. */
  private fun startThePractice(role: Role) {
    show(role = role, catalog = bothRoles())
    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).assertIsDisplayed().performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE).assertIsDisplayed()
    assertEquals(0, home.starts)
  }

  @Test fun anExplorersLastPageStartsItsPractice() = startThePractice(Role.EXPLORER)

  @Test fun aVenuesLastPageStartsItsPractice() = startThePractice(Role.VENUE)

  @Test
  fun withAPracticeOfferedGetStartedStillOpensHome() {
    show(catalog = bothRoles())
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE).assertDoesNotExist()
    assertTrue(ALICE in store.seen)
  }

  @Test
  fun skipOpensHomeEvenOnTheLastPage() {
    show()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertTrue(ALICE in store.seen)
  }

  @Test
  fun anExplorerWhoSawThePagesGoesStraightHome() {
    store.seen += ALICE
    show()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
  }

  @Test
  fun backTurnsBackAPage_andOnTheFirstPageLeavesTheApp() {
    show()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()

    back()
    assertPage("Find quests around you", 1)
    assertEquals(0, backsToTheActivity)

    back()
    assertEquals(1, backsToTheActivity)
  }

  @Test
  fun nothingShowsUntilItIsKnownWhetherThePagesWereSeen() {
    val answer = CompletableDeferred<Boolean>()
    val slow =
        object : OnboardingStore by store {
          override suspend fun wasSeen(uid: String) = answer.await()
        }
    show(store = slow)

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText(HomeProbe.TEXT).assertDoesNotExist()

    answer.complete(true)
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertEquals(1, home.starts)
  }

  @Test
  fun withoutAModelTheGateMakesItsOwn() {
    compose.setContent {
      WithAppContainer(TestAppContainer(onboarding = store)) {
        AroundAppTheme { OnboardingGate(ALICE, Role.EXPLORER) { home.Content() } }
      }
    }

    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertTrue(ALICE in store.seen)
  }

  /** The gate on pages with a button that starts the first tutorial of [catalog], if any. */
  private fun showWithPractice(catalog: TutorialCatalog) {
    compose.setContent {
      WithAppContainer(TestAppContainer(onboarding = store)) {
        AroundAppTheme {
          OnboardingGate(
              ALICE,
              Role.EXPLORER,
              catalog = catalog,
              pages = { _, onPractice ->
                if (onPractice == null) Text("No practice")
                else Button(onClick = onPractice) { Text("Practice") }
              },
          ) {
            home.Content()
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun tutorialFor(id: String, role: Role) =
      tutorial(id, version = 1, role = role) {
        title(android.R.string.ok)
        step(android.R.string.copy) { false }
      }

  @Test
  fun leavingTheTutorialStartedFromThePagesGoesHome_andCountsAsHavingSeenThem() {
    showWithPractice(
        TutorialCatalog(listOf(tutorialFor("v", Role.VENUE), tutorialFor("e", Role.EXPLORER)))
    )

    compose.onNodeWithText("Practice").performClick()
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.APP).assertIsDisplayed()
    assertEquals(0, home.starts)
    assertTrue(store.seen.isEmpty())

    compose.onNodeWithTag(C.Tag.TUTORIAL_LEAVE).performClick()
    compose.waitForIdle()

    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()
    assertEquals(1, home.starts)
    assertTrue(ALICE in store.seen)
    assertTrue(store.done.isEmpty())
  }

  @Test
  fun aRoleWithoutATutorialIsNotOfferedOne() {
    showWithPractice(TutorialCatalog(listOf(tutorialFor("v", Role.VENUE))))

    compose.onNodeWithText("No practice").assertIsDisplayed()
  }

  @Test
  fun anotherExplorerSigningInOnTheSameScreenSeesThePages() {
    var uid by mutableStateOf(ALICE)
    compose.setContent {
      WithAppContainer(TestAppContainer(onboarding = store)) {
        AroundAppTheme { OnboardingGate(uid, Role.EXPLORER) { home.Content() } }
      }
    }
    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.onNodeWithText(HomeProbe.TEXT).assertIsDisplayed()

    // Alice signs out and Bob signs in, without the gate leaving the screen or its ViewModel store
    uid = BOB
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertIsDisplayed()
  }

  @Test
  fun theOpenPageSurvivesRotation() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent { AroundAppTheme { OnboardingScreen(Role.EXPLORER, onDone = {}) } }
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.waitForIdle()

    restoration.emulateSavedInstanceStateRestore()

    assertPage("Go with others", 2)
  }

  private companion object {
    /** Into a page turn, before it reaches halfway. */
    const val PART_OF_A_PAGE_TURN_MS = 16L
    /** Past halfway through a page turn, before it ends. */
    const val MOST_OF_A_PAGE_TURN_MS = 250L
  }
}
