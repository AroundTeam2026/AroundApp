// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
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
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

  /** The gate over a "Home" text, as when the user [uid] reaches home. */
  private fun show(uid: String = "alice", role: Role = Role.EXPLORER) {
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
      AroundAppTheme {
        OnboardingGate(uid, role, store, model) {
          DisposableEffect(Unit) {
            homeStarts++
            onDispose {}
          }
          Text("Home")
        }
      }
    }
    compose.waitForIdle()
  }

  private fun assertPage(title: String, position: Int) {
    compose.onNodeWithText(title).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.ONBOARDING_DOTS)
        .assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                "Page $position of 3",
            )
        )
  }

  private fun back() {
    // Lets a page turn finish first, as a person would see it before pressing Back
    compose.waitForIdle()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
  }

  @Test
  fun nextGoesThroughTheThreePages_toThePractice() {
    show()

    assertPage("Find quests around you", 1)
    assertEquals(0, homeStarts)
    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Go with others", 2)

    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Prove it and get your reward", 3)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertDoesNotExist()
    compose.onNodeWithText("Practice · step 1 of 4").assertIsDisplayed()
    assertEquals(0, homeStarts)
  }

  @Test
  fun leavingThePracticeOpensHome_andRemembersIt() {
    show()
    repeat(2) { compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick() }
    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).performClick()

    compose.onNodeWithTag(C.Tag.PRACTICE_LEAVE).performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Home").assertIsDisplayed()
    assertTrue("alice" in store.seen)
  }

  @Test
  fun aVenueSeesItsOwnPages_andItsOwnPractice() {
    show("cafe", Role.VENUE)

    assertPage("Post quests", 1)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Welcome the parties", 2)
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    assertPage("Check their proof", 3)

    compose.onNodeWithTag(C.Tag.ONBOARDING_START_PRACTICE).performClick()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.PRACTICE_PUBLISH).assertIsDisplayed()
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
  fun skipOpensHomeFromAnyPage() {
    show()
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()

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
  fun anotherExplorerOnThePhoneStillSeesThem() {
    store.seen += "alice"
    show("bob")

    compose.onNodeWithTag(C.Tag.ONBOARDING).assertIsDisplayed()
    assertEquals(0, homeStarts)
  }

  @Test
  fun aFailedWriteStillOpensHome() {
    store.failWrites = true
    show()

    compose.onNodeWithTag(C.Tag.ONBOARDING_SKIP).performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Home").assertIsDisplayed()
    assertFalse("alice" in store.seen)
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
  fun theOpenPageSurvivesRotation() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      AroundAppTheme { OnboardingScreen(Role.EXPLORER, onSkip = {}, onStartPractice = {}) }
    }
    compose.onNodeWithTag(C.Tag.ONBOARDING_NEXT).performClick()
    compose.waitForIdle()

    restoration.emulateSavedInstanceStateRestore()

    assertPage("Go with others", 2)
  }
}
