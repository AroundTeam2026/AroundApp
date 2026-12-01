// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Both practices played through their real screens, with a venue and a party that answer at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class PracticeFlowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var ends = 0

  private fun bannerSays(text: String) {
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.PRACTICE_TEXT).assertIsDisplayed()
    compose
        .onNode(hasTestTag(C.Tag.PRACTICE_TEXT) and hasText(text, substring = true))
        .assertExists()
  }

  @Test
  fun anExplorerFindsAcceptsProvesAndGetsTheReward() {
    val model = ExplorerPracticeViewModel(replyDelayMs = 0)
    compose.setContent { AroundAppTheme { ExplorerPractice(onDone = { ends++ }, model = model) } }
    bannerSays("Open the practice quest")
    compose.onNodeWithText("Practice · step 1 of 4").assertIsDisplayed()

    compose.onNodeWithText("Ask for the special of the day").performClick()
    bannerSays("Accept it")

    compose.onNodeWithTag(C.Tag.ACCEPT_QUEST_BUTTON).performClick()
    bannerSays("Friends join your party with its code")
    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_PARTY_CODE).performScrollTo().assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.SUBMIT_PROOF_BUTTON).performClick()
    bannerSays("Type what the quest asks for")
    compose.onNodeWithTag(C.Tag.COMPLETION_ANSWER).performTextInput("A pumpkin latte")
    compose.onNodeWithTag(C.Tag.COMPLETION_SUBMIT).performClick()

    bannerSays("the reward is yours")
    compose.onNodeWithTag(C.Tag.PRACTICE_LEAVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.PRACTICE_FINISH).performClick()
    assertEquals(1, ends)
  }

  @Test
  fun leavingEndsThePracticeAtAnyStep() {
    val model = ExplorerPracticeViewModel(replyDelayMs = 0)
    compose.setContent { AroundAppTheme { ExplorerPractice(onDone = { ends++ }, model = model) } }

    compose.onNodeWithTag(C.Tag.PRACTICE_LEAVE).performClick()

    assertEquals(1, ends)
  }

  @Test
  fun aVenueWritesAQuest_approvesTheParty_andReviewsItsProof() {
    val model = VenuePracticeViewModel("Come with friends", "Tell us the special", 0L)
    compose.setContent { AroundAppTheme { VenuePractice(onDone = { ends++ }, model = model) } }
    bannerSays("Write a practice quest")
    compose.onNodeWithTag(C.Tag.PRACTICE_PUBLISH).assertIsNotEnabled()

    compose.onNodeWithTag(C.Tag.CREATE_QUEST_TITLE).performTextInput("Free coffee")
    compose.onNodeWithTag(C.Tag.PRACTICE_PUBLISH).performScrollTo().assertIsEnabled().performClick()

    bannerSays("booked your quest")
    compose.onNodeWithTag(C.Tag.DASHBOARD_ROW_DECLINE).performClick()
    bannerSays("approve it to go on")
    compose.onNodeWithTag(C.Tag.DASHBOARD_ROW_APPROVE).performClick()

    bannerSays("Open it")
    compose.onNodeWithTag("${C.Tag.DASHBOARD_PROOF_ROW}_practice-proof").performClick()

    bannerSays("Approve it if it matches")
    compose.onNodeWithText("The special was a pumpkin latte!").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.REVIEW_PROOF_APPROVE).performClick()

    bannerSays("earn their rewards")
    compose.onNodeWithTag(C.Tag.PRACTICE_FINISH).performClick()
    assertEquals(1, ends)
  }
}
