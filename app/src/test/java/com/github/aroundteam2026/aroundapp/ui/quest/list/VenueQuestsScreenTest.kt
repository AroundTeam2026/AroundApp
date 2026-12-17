// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.list

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeRefusedQuestWritesStore
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.fakeRefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LANDSCAPE_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
class VenueQuestsScreenTest {
  @get:Rule val compose = createComposeRule()
  private var formsOpened = 0
  private val questsEdited = mutableListOf<String>()
  private val archiveCalls = mutableListOf<Pair<String, Boolean>>()

  private fun show(state: VenueQuestsUiState) {
    compose.setContent {
      AroundAppTheme {
        VenueQuestsContent(
            state,
            onCreateQuest = { formsOpened++ },
            onRetry = {},
            onEditQuest = { questsEdited += it },
            onSetArchived = { quest, archived -> archiveCalls += quest.id to archived },
        )
      }
    }
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  /** The text of every node tagged [tag], top to bottom. */
  private fun texts(tag: String) =
      compose.onAllNodesWithTag(tag).fetchSemanticsNodes().map {
        it.config[SemanticsProperties.Text].joinToString()
      }

  @Test
  fun eachQuestShowsItsTitleAndStatusInOrder() {
    val statuses = listOf(QuestStatus.DRAFT, QuestStatus.ACTIVE, QuestStatus.ARCHIVED)
    show(
        VenueQuestsUiState.Loaded(
            statuses.map { testQuest(id = it.name, title = it.name, status = it) }
        )
    )

    assertEquals(statuses.map { it.name }, texts(C.Tag.VENUE_QUEST_TITLE))
    assertEquals(
        listOf(
                R.string.venue_quests_status_draft,
                R.string.venue_quests_status_active,
                R.string.venue_quests_status_archived,
            )
            .map(::string),
        texts(C.Tag.VENUE_QUEST_STATUS),
    )
    compose.onNodeWithTag(C.Tag.VENUE_NEW_QUEST).performClick()
    assertEquals(1, formsOpened)
  }

  @Test
  fun aQuestTheServerHasNotConfirmedIsWaitingToSendAndCanStillBeEditedAndArchived() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest(id = "fox").copy(pendingWrite = true))))

    compose
        .onNodeWithTag(C.Tag.VENUE_QUEST_SENDING)
        .assertIsDisplayed()
        .assertTextEquals(string(R.string.waiting_to_send))
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_EDIT).performClick()
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE).performClick()
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_CONFIRM).performClick()

    assertEquals(listOf("fox"), questsEdited)
    assertEquals(listOf("fox" to true), archiveCalls)
  }

  @Test
  fun aQuestTheServerHasConfirmedIsNotWaitingToSend() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest())))

    compose.onNodeWithTag(C.Tag.VENUE_QUEST_TITLE).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_SENDING).assertDoesNotExist()
  }

  @Test
  fun aQuestsPencilEditsIt() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest(id = "a"), testQuest(id = "b"))))

    compose.onAllNodesWithTag(C.Tag.VENUE_QUEST_EDIT)[1].performClick()

    assertEquals(listOf("b"), questsEdited)
  }

  // TalkBack names the quest each pencil edits
  @Test
  fun thePencilNamesItsQuest() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest(title = "Fox"))))

    compose
        .onNodeWithTag(C.Tag.VENUE_QUEST_EDIT)
        .assertContentDescriptionEquals(
            ApplicationProvider.getApplicationContext<Context>()
                .getString(R.string.venue_quests_edit, "Fox")
        )
  }

  @Test
  fun archivingAsksFirstAndArchivesOnceConfirmed() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest(id = "fox"))))

    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE).performClick()
    assertEquals(emptyList<Pair<String, Boolean>>(), archiveCalls)
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_CONFIRM).performClick()

    assertEquals(listOf("fox" to true), archiveCalls)
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_CONFIRM).assertDoesNotExist()
  }

  @Test
  fun keepingTheQuestClosesTheDialogWithoutArchiving() {
    show(VenueQuestsUiState.Loaded(listOf(testQuest(id = "fox"))))

    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE).performClick()
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_KEEP).performClick()

    assertEquals(emptyList<Pair<String, Boolean>>(), archiveCalls)
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_CONFIRM).assertDoesNotExist()
  }

  @Test
  fun anArchivedQuestsBoxUnarchivesItAtOnce() {
    show(
        VenueQuestsUiState.Loaded(
            listOf(testQuest(id = "fox", title = "Fox", status = QuestStatus.ARCHIVED))
        )
    )

    compose
        .onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE)
        .assertContentDescriptionEquals(
            ApplicationProvider.getApplicationContext<Context>()
                .getString(R.string.venue_quests_unarchive, "Fox")
        )
        .performClick()

    assertEquals(listOf("fox" to false), archiveCalls)
    compose.onNodeWithTag(C.Tag.VENUE_QUEST_ARCHIVE_CONFIRM).assertDoesNotExist()
  }

  @Test
  fun noQuestsOffersToCreateTheFirstInsteadOfThePlus() {
    show(VenueQuestsUiState.Loaded(emptyList()))

    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_EMPTY).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_NEW_QUEST).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_CREATE_FIRST).performClick()
    assertEquals(1, formsOpened)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscapeUnderATutorialsBannerTheFirstQuestCanStillBeCreated() {
    showNoQuestsIn(LANDSCAPE_TAB_HEIGHT)

    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_CREATE_FIRST).performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_CREATE_FIRST).performClick()
    assertEquals(1, formsOpened)
  }

  /** Shows the tab without quests, [height] tall, as it is between the app's bars. */
  private fun showNoQuestsIn(height: Dp) {
    compose.setContent {
      AroundAppTheme {
        Box(Modifier.height(height)) {
          VenueQuestsContent(
              VenueQuestsUiState.Loaded(emptyList()),
              onCreateQuest = { formsOpened++ },
              onRetry = {},
          )
        }
      }
    }
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onANarrowPhoneWithALargeFontTheCreateFirstButtonFitsAndCentresItsWrappedLabel() {
    show(VenueQuestsUiState.Loaded(emptyList()))

    // The button's Figma height
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.VENUE_QUESTS_CREATE_FIRST,
        string(R.string.venue_quests_create_first),
        minHeight = CREATE_FIRST_BUTTON_HEIGHT,
    )
  }

  @Test
  fun tryingAgainAfterALoadErrorListsTheQuests() {
    val failingOnce = failingFirstListen(FakeQuestRepository())
    val viewModel =
        VenueQuestsViewModel(FakeAuthRepository(VENUE_ID), failingOnce, ::fakeRefusedQuestWrites)
    compose.setContent {
      AroundAppTheme { VenueQuestsScreen(viewModel, onCreateQuest = { formsOpened++ }) }
    }
    compose
        .onNodeWithTag(C.Tag.VENUE_QUESTS_FAILED)
        .assertTextEquals(string(R.string.venue_quests_failed))

    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_RETRY).performClick()

    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_FAILED).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_EMPTY).assertIsDisplayed()
  }

  @Test
  fun aQuestWriteTheServerRefusedIsToldOnceInASnackbar() {
    val listed = MutableStateFlow<List<Quest>>(emptyList())
    val viewModel =
        VenueQuestsViewModel(
            FakeAuthRepository(VENUE_ID),
            ScriptedQuestRepository(questsByVenue = { listed }),
            ::fakeRefusedQuestWrites,
        )
    compose.setContent { AroundAppTheme { VenueQuestsScreen(viewModel, onCreateQuest = {}) } }
    listed.value = listOf(testQuest(id = "fox", venueId = VENUE_ID).copy(pendingWrite = true))
    compose.waitForIdle()
    compose.onNodeWithText(string(R.string.venue_quests_write_refused)).assertDoesNotExist()

    // The server refuses it: Firestore takes the quest back out of the list
    listed.value = emptyList()
    compose.waitForIdle()

    compose.onNodeWithText(string(R.string.venue_quests_write_refused)).assertIsDisplayed()
    // Kept while it shows, and cleared once it is gone, so a recreated screen doesn't say it again
    assertTrue(viewModel.refusalNotice.value)
    compose.mainClock.advanceTimeBy(SNACKBAR_LONG_ENOUGH_MS)
    compose.waitForIdle()
    assertFalse(viewModel.refusalNotice.value)
  }

  // Rotating the phone or leaving the tab cancels the snackbar: the venue must still be told
  @Test
  fun aRefusalIsNotMarkedToldIfTheTabLeavesBeforeItWasShownThrough() {
    val remembered = FakeRefusedQuestWritesStore()
    val listed = MutableStateFlow<List<Quest>>(emptyList())
    val viewModel =
        VenueQuestsViewModel(
            FakeAuthRepository(VENUE_ID),
            ScriptedQuestRepository(questsByVenue = { listed }),
            { RefusedQuestWrites(remembered) },
        )
    var onTab by mutableStateOf(true)
    compose.setContent {
      AroundAppTheme { if (onTab) VenueQuestsScreen(viewModel, onCreateQuest = {}) }
    }
    listed.value = listOf(testQuest(id = "fox", venueId = VENUE_ID).copy(pendingWrite = true))
    compose.waitForIdle()
    listed.value = emptyList()
    compose.waitForIdle()
    compose.onNodeWithText(string(R.string.venue_quests_write_refused)).assertIsDisplayed()

    onTab = false
    compose.waitForIdle()

    assertTrue(viewModel.refusalNotice.value)
    assertTrue(RefusedQuestWrites(remembered).hasUnreportedRefusal)
  }

  @Test
  fun loadingShowsProgress() {
    show(VenueQuestsUiState.Loading)
    compose.onNodeWithTag(C.Tag.VENUE_QUESTS_LOADING).assertIsDisplayed()
  }

  private companion object {
    const val VENUE_ID = "venue-1"

    /** What a tutorial's banner and the bars leave the tab on a phone in landscape. */
    val LANDSCAPE_TAB_HEIGHT = 190.dp

    /** Longer than a snackbar stays, so one that is shown has gone by then. */
    const val SNACKBAR_LONG_ENOUGH_MS = 10_000L
  }
}
