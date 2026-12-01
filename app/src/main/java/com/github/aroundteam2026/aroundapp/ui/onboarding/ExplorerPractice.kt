// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.Completion
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.MAX_TEXT_ANSWER_LENGTH
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.ui.completion.CompletionContent
import com.github.aroundteam2026.aroundapp.ui.completion.CompletionFormStatus
import com.github.aroundteam2026.aroundapp.ui.completion.CompletionUiState
import com.github.aroundteam2026.aroundapp.ui.map.NearbyQuest
import com.github.aroundteam2026.aroundapp.ui.map.NearbyQuestPager
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.theme.AroundShapes
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import com.github.aroundteam2026.aroundapp.ui.venuepage.QuestDetailsScreen
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageQuest
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageStatus
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the explorer's practice quest stands; [number] is the step the banner shows. */
enum class ExplorerPracticeStep(val number: Int, @param:StringRes val text: Int) {
  /** The practice quest in the list of quests nearby. */
  FIND(1, R.string.practice_explorer_find),
  /** Its page, not accepted yet. */
  ACCEPT(2, R.string.practice_explorer_accept),
  /** Accepted; the practice venue approves the booking in a moment. */
  BOOKED(2, R.string.practice_explorer_booked),
  /** Approved: the party code shows, and so does "Submit proof". */
  SHARE(3, R.string.practice_explorer_share),
  /** The proof form. */
  PROOF(3, R.string.practice_explorer_proof),
  /** Sent; the practice venue approves the proof in a moment. */
  CHECKING(4, R.string.practice_explorer_checking),
  /** Approved: the reward is theirs, and "Finish" ends the practice. */
  DONE(4, R.string.practice_explorer_done),
}

/** The practice's state: its [step], and the [answer] typed in the proof form. */
data class ExplorerPracticeState(
    val step: ExplorerPracticeStep = ExplorerPracticeStep.FIND,
    val answer: String = "",
)

/**
 * Plays a quest from finding it to getting its reward, against a practice venue that answers on its
 * own after [replyDelayMs]. Nothing is written anywhere, so it also works offline.
 */
class ExplorerPracticeViewModel(private val replyDelayMs: Long = PRACTICE_REPLY_MS) : ViewModel() {
  private val _state = MutableStateFlow(ExplorerPracticeState())
  val state: StateFlow<ExplorerPracticeState> = _state.asStateFlow()

  /** Opens the practice quest from the list. */
  fun open() {
    move(ExplorerPracticeStep.FIND, ExplorerPracticeStep.ACCEPT)
  }

  /** Accepts it; the practice venue approves the booking a moment later. */
  fun accept() {
    if (move(ExplorerPracticeStep.ACCEPT, ExplorerPracticeStep.BOOKED)) {
      replyLater(ExplorerPracticeStep.BOOKED, ExplorerPracticeStep.SHARE)
    }
  }

  /** Cancels the booking, back to accepting. */
  fun cancel() {
    move(ExplorerPracticeStep.SHARE, ExplorerPracticeStep.ACCEPT)
  }

  /** "Submit proof" on the quest's page. */
  fun startProof() {
    move(ExplorerPracticeStep.SHARE, ExplorerPracticeStep.PROOF)
  }

  fun answer(text: String) {
    if (_state.value.step == ExplorerPracticeStep.PROOF) {
      _state.update { it.copy(answer = text.take(MAX_TEXT_ANSWER_LENGTH)) }
    }
  }

  /** Sends the proof; the practice venue approves it a moment later. */
  fun send() {
    if (_state.value.answer.isBlank()) return
    if (move(ExplorerPracticeStep.PROOF, ExplorerPracticeStep.CHECKING)) {
      replyLater(ExplorerPracticeStep.CHECKING, ExplorerPracticeStep.DONE)
    }
  }

  /**
   * Back: the proof form returns to the quest's page, and the page, before accepting, to the list.
   */
  fun back() {
    move(ExplorerPracticeStep.PROOF, ExplorerPracticeStep.SHARE) ||
        move(ExplorerPracticeStep.ACCEPT, ExplorerPracticeStep.FIND)
  }

  private fun move(from: ExplorerPracticeStep, to: ExplorerPracticeStep): Boolean {
    if (_state.value.step != from) return false
    _state.update { it.copy(step = to) }
    return true
  }

  private fun replyLater(from: ExplorerPracticeStep, to: ExplorerPracticeStep) {
    viewModelScope.launch {
      delay(replyDelayMs)
      move(from, to)
    }
  }
}

/**
 * The explorer's practice: the real list of quests nearby, quest page and proof form, played with a
 * practice quest under a [PracticeFrame]. [onDone] ends it, from "Leave" or "Finish".
 */
@Composable
internal fun ExplorerPractice(
    onDone: () -> Unit,
    model: ExplorerPracticeViewModel = viewModel(key = "explorer-practice"),
) {
  val state by model.state.collectAsStateWithLifecycle()
  val step = state.step
  val venueName = stringResource(R.string.practice_venue_name)
  val quest =
      VenuePageQuest(
          questId = PRACTICE_QUEST_ID,
          title = stringResource(R.string.practice_quest_title),
          description = stringResource(R.string.practice_quest_description),
          requirements = stringResource(R.string.practice_quest_requirements),
          proofType = ProofType.TEXT,
          minPartySize = 1,
          reward = Reward.FreeItem(stringResource(R.string.practice_reward), specifics = null),
      )
  BackHandler(enabled = step == ExplorerPracticeStep.ACCEPT || step == ExplorerPracticeStep.PROOF) {
    model.back()
  }
  PracticeFrame(
      step = step.number,
      text = stringResource(step.text),
      finished = step == ExplorerPracticeStep.DONE,
      onEnd = onDone,
  ) {
    when (step) {
      ExplorerPracticeStep.FIND ->
          Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.padding(AroundSpacing.ScreenHorizontal), Alignment.TopCenter) {
              Surface(shape = AroundShapes.large, color = MaterialTheme.colorScheme.surface) {
                NearbyQuestPager(
                    listOf(nearbyQuest(quest, venueName)),
                    locationOn = true,
                    onOpenQuest = { model.open() },
                    onShowOnMap = { model.open() },
                    modifier = Modifier.padding(AroundSpacing.Large),
                )
              }
            }
          }
      ExplorerPracticeStep.PROOF ->
          CompletionContent(
              CompletionUiState(
                  status = CompletionFormStatus.READY,
                  questTitle = quest.title,
                  proofType = ProofType.TEXT,
                  answer = state.answer,
                  requirements = quest.requirements,
              ),
              venueName,
              onAnswerChange = model::answer,
              onSubmit = model::send,
              onBack = model::back,
              onRetry = {},
              onRequestLocation = {},
              photoPicker = {},
          )
      else ->
          QuestDetailsScreen(
              practicePage(step, quest, venueName, state.answer),
              quest,
              onBack = model::back,
              onAccept = model::accept,
              onCancel = model::cancel,
              onSubmitProof = { model.startProof() },
          )
    }
  }
}

private fun nearbyQuest(quest: VenuePageQuest, venueName: String) =
    NearbyQuest(
        venueId = PRACTICE_VENUE_ID,
        venueName = venueName,
        avatar = VenueAvatar.Initials(initialsOf(venueName)),
        questId = quest.questId,
        title = quest.title,
        reward = quest.reward,
        minPartySize = quest.minPartySize,
        exactPartySize = false,
        distanceMeters = PRACTICE_DISTANCE_METERS,
    )

/**
 * The quest page at [step]: booked from BOOKED, approved from SHARE, with a proof from CHECKING.
 */
internal fun practicePage(
    step: ExplorerPracticeStep,
    quest: VenuePageQuest,
    venueName: String,
    answer: String,
): VenuePageUiState {
  val booked = step >= ExplorerPracticeStep.BOOKED
  val proof =
      if (step >= ExplorerPracticeStep.CHECKING) {
        Completion(
            id = PRACTICE_COMPLETION_ID,
            reservationId = PRACTICE_RESERVATION_ID,
            venueId = PRACTICE_VENUE_ID,
            explorerUid = PRACTICE_EXPLORER_UID,
            proof = Proof.Text(answer),
            status =
                if (step == ExplorerPracticeStep.DONE) CompletionStatus.APPROVED
                else CompletionStatus.PENDING,
            rejectReason = null,
            submittedAt = 0L,
        )
      } else null
  return VenuePageUiState(
      status = VenuePageStatus.LOADED,
      venueName = venueName,
      avatar = VenueAvatar.Initials(initialsOf(venueName)),
      quests = listOf(quest),
      selectedQuestId = quest.questId,
      detailQuestId = quest.questId,
      acceptedParties = if (booked) mapOf(quest.questId to 1) else emptyMap(),
      reservationIds = if (booked) mapOf(quest.questId to PRACTICE_RESERVATION_ID) else emptyMap(),
      approvedIds =
          if (step >= ExplorerPracticeStep.SHARE) setOf(PRACTICE_RESERVATION_ID) else emptySet(),
      partyCodes =
          if (booked) mapOf(PRACTICE_RESERVATION_ID to PRACTICE_PARTY_CODE) else emptyMap(),
      completions = proof?.let { mapOf(PRACTICE_RESERVATION_ID to it) } ?: emptyMap(),
  )
}

/**
 * The first letters of [name]'s first two words, as the real screens show a venue without a
 * picture.
 */
private fun initialsOf(name: String) =
    name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()

/** How long the practice venue takes to answer, so the explorer sees the wait. */
internal const val PRACTICE_REPLY_MS = 1_500L
private const val PRACTICE_VENUE_ID = "practice-venue"
private const val PRACTICE_QUEST_ID = "practice-quest"
private const val PRACTICE_RESERVATION_ID = "practice-reservation"
private const val PRACTICE_COMPLETION_ID = "practice-completion"
private const val PRACTICE_EXPLORER_UID = "practice-explorer"
private const val PRACTICE_PARTY_CODE = "TRY123"
private const val PRACTICE_DISTANCE_METERS = 120.0
