// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.aroundteam2026.aroundapp.model.address.FakeAddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_TITLE
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests that "Discard changes?" doesn't outlive the changes it asks about (#1065): the question is
 * saved with the screen, but a form restored after the app was closed starts empty.
 */
@RunWith(RobolectricTestRunner::class)
class CreateQuestDiscardRestoreTest {
  @get:Rule val compose = createComposeRule()

  private fun newViewModel() =
      CreateQuestViewModel(
          FakeAuthRepository(),
          FakeVenueRepository(),
          FakeQuestRepository(),
          FakeAddressSearchRepository(),
      )

  @Test
  fun aRestoredQuestionOverAnEmptyFormIsDropped() {
    var viewModel by mutableStateOf(newViewModel())
    val restoration = StateRestorationTester(compose)
    restoration.setContent { AroundAppTheme { CreateQuestScreen(viewModel, {}, {}) } }
    viewModel.updateTitle(VALID_TITLE)
    compose.onNodeWithTag(C.Tag.CREATE_QUEST_CLOSE).performClick()
    compose.onNodeWithTag(C.Tag.CREATE_QUEST_DISCARD_CONFIRM).assertExists()

    // The app was closed: the screen's state comes back, the form's doesn't
    viewModel = newViewModel()
    restoration.emulateSavedInstanceStateRestore()

    compose.onNodeWithTag(C.Tag.CREATE_QUEST_DISCARD_CONFIRM).assertDoesNotExist()

    // Nor does it come back with the next change, unasked
    viewModel.updateTitle(VALID_TITLE)
    compose.onNodeWithTag(C.Tag.CREATE_QUEST_DISCARD_CONFIRM).assertDoesNotExist()
  }
}
