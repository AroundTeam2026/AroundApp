// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.aroundteam2026.aroundapp.model.onboarding.FakeOnboardingStore
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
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

  /** How many times home started. */
  private var homeStarts = 0

  /** Back presses the gate let through, which would leave the app. */
  private var backsToTheActivity = 0

  /** Stands in for the explorer's home, counting how many times it started. */
  @Composable
  private fun Home() {
    DisposableEffect(Unit) {
      homeStarts++
      onDispose {}
    }
    Text("Home")
  }

  /** The gate over [Home] on [store], as when the explorer [uid] reaches home. */
  private fun show(uid: String = "alice", store: OnboardingStore = this.store) {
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
    compose.setContent { AroundAppTheme { OnboardingGate(uid, store, model) { Home() } } }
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
    assertEquals(0, homeStarts)
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Go with others", 2)

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Prove it and get your reward", 3)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText("Home").assertIsDisplayed()
    assertEquals(1, homeStarts)
    assertTrue("alice" in store.seen)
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
    assertEquals(0, homeStarts)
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

  @Test
  fun skipOpensHomeEvenOnTheLastPage() {
    show()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.onNodeWithTag(C.Tag.ONBOARDING_GET_STARTED).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Home").assertIsDisplayed()
    assertTrue("alice" in store.seen)
  }

  @Test
  fun anExplorerWhoSawThePagesGoesStraightHome() {
    store.seen += "alice"
    show()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText("Home").assertIsDisplayed()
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
        object : OnboardingStore {
          override suspend fun wasSeen(uid: String) = answer.await()

          override suspend fun markSeen(uid: String) = Unit
        }
    show(store = slow)

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText("Home").assertDoesNotExist()

    answer.complete(true)
    compose.waitForIdle()

    compose.onNodeWithText("Home").assertIsDisplayed()
    assertEquals(1, homeStarts)
  }

  @Test
  fun withoutAModelTheGateMakesItsOwn() {
    compose.setContent { AroundAppTheme { OnboardingGate("alice", store) { Home() } } }

    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Home").assertIsDisplayed()
    assertTrue("alice" in store.seen)
  }

  @Test
  fun thePreviewShowsTheFirstPage() {
    compose.setContent { OnboardingScreenPreview() }

    assertPage("Find quests around you", 1)
  }

  @Test
  fun theOpenPageSurvivesRotation() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent { AroundAppTheme { OnboardingScreen(onDone = {}) } }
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
