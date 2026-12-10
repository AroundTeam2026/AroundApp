// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** The venue page hands its chat to the details of an approved reservation (#872). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VenuePageChatTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun theMessagesTabOfAnApprovedReservationShowsTheChatOfThatReservation() {
    compose.setContent {
      AroundAppTheme {
        VenuePageOnFakes(
            VENUE,
            onBack = {},
            onSubmitProof = { _, _ -> },
            approvedQuestId = QUEST,
            arrivalQuestId = QUEST,
            chat = { id -> Text("chat of $id") },
        )
      }
    }
    compose.waitUntil {
      compose.onAllNodesWithTag(C.Tag.QUEST_DETAIL_TAB_MESSAGES).fetchSemanticsNodes().isNotEmpty()
    }

    compose.onNodeWithTag(C.Tag.QUEST_DETAIL_TAB_MESSAGES).performClick()

    compose.onNodeWithText("chat of $APPROVED_RESERVATION_ID").assertIsDisplayed()
  }

  private companion object {
    const val VENUE = "venue-1"
    const val QUEST = "quest-1"
  }
}
