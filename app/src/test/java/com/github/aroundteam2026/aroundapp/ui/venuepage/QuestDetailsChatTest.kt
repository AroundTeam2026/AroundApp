// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venuepage

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The chat on the quest details (#872): the Details | Messages switch exists only for an approved
 * reservation, Messages shows the chat in place of the details, and Details brings them back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class QuestDetailsChatTest {
  @get:Rule val compose = createComposeRule()

  private val quest =
      VenuePageQuest(
          questId = QUEST,
          title = "Find the hidden fox",
          description = "Spot the ceramic fox.",
          requirements = "",
          proofType = ProofType.PHOTO,
          minPartySize = 2,
          reward = null,
      )

  private var chatOf: String? = null

  private val chat: @Composable (String) -> Unit = { id ->
    chatOf = id
    Text("The chat of $id", Modifier.testTag(CHAT))
  }

  private fun show(approved: Boolean, withChat: Boolean = true, onBack: () -> Unit = {}) {
    val state =
        VenuePageUiState(
            status = VenuePageStatus.LOADED,
            venueName = "Café Lumen",
            quests = listOf(quest),
            selectedQuestId = QUEST,
            detailQuestId = QUEST,
            acceptedParties = mapOf(QUEST to 2),
            reservationIds = mapOf(QUEST to RESERVATION),
            approvedIds = if (approved) setOf(RESERVATION) else emptySet(),
        )
    compose.setContent {
      AroundAppTheme {
        QuestDetailsScreen(
            state,
            quest,
            onBack = onBack,
            onAccept = {},
            onCancel = {},
            chat = chat.takeIf { withChat },
        )
      }
    }
    compose.waitForIdle()
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  @Test
  fun anApprovedReservation_hasTheSwitch_onDetails() {
    show(approved = true)

    node(C.Tag.QUEST_DETAIL_TAB_DETAILS).assertIsSelected()
    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).assertIsDisplayed()
    node(C.Tag.QUEST_DETAIL_DESCRIPTION).assertIsDisplayed()
    node(CHAT).assertDoesNotExist()
  }

  @Test
  fun aReservationNotYetApproved_hasNoSwitchAndNoChat() {
    show(approved = false)

    node(C.Tag.QUEST_DETAIL_TAB_DETAILS).assertDoesNotExist()
    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).assertDoesNotExist()
    assertNull(chatOf)
  }

  @Test
  fun withoutAChat_noSwitchEvenWhenApproved() {
    show(approved = true, withChat = false)

    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).assertDoesNotExist()
  }

  @Test
  fun messagesShowsTheChatOfTheReservation_inPlaceOfTheDetails_andDetailsBringsThemBack() {
    show(approved = true)

    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).performClick()

    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).assertIsSelected()
    node(CHAT).assertIsDisplayed()
    assertEquals(RESERVATION, chatOf)
    node(C.Tag.QUEST_DETAIL_DESCRIPTION).assertDoesNotExist()

    node(C.Tag.QUEST_DETAIL_TAB_DETAILS).performClick()

    node(C.Tag.QUEST_DETAIL_DESCRIPTION).assertIsDisplayed()
    node(CHAT).assertDoesNotExist()
  }

  @Test
  fun back_fromMessages_showsTheDetailsFirst_thenLeaves() {
    var backs = 0
    show(approved = true, onBack = { backs++ })
    node(C.Tag.QUEST_DETAIL_TAB_MESSAGES).performClick()

    Espresso.pressBack()

    assertEquals(0, backs)
    node(CHAT).assertDoesNotExist()
    node(C.Tag.QUEST_DETAIL_TAB_DETAILS).assertIsSelected()

    Espresso.pressBack()

    assertEquals(1, backs)
  }

  private companion object {
    const val QUEST = "quest-1"
    const val RESERVATION = "reservation-1"
    const val CHAT = "test_chat"
  }
}
