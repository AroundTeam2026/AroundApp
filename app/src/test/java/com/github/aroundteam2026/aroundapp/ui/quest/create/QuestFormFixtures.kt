// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_DESCRIPTION
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_REQUIREMENTS
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_TITLE

/**
 * The text of a valid quest form, shared by the quest form's tests so each doesn't type its own.
 * With these and a placed venue location (`TEST_LOCATION`), a form without a reward can be saved.
 */
object QuestFormFixtures {
  const val VALID_TITLE = "Find the fox"
  const val VALID_DESCRIPTION = "A fox hides here."
  const val VALID_REQUIREMENTS = "Order a drink."
}

/** Types [VALID_TITLE], [VALID_DESCRIPTION] and [VALID_REQUIREMENTS] into this form. */
fun CreateQuestViewModel.fillValid() {
  updateTitle(VALID_TITLE)
  updateDescription(VALID_DESCRIPTION)
  updateRequirements(VALID_REQUIREMENTS)
}
