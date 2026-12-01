// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.dashboard.DashboardProof
import com.github.aroundteam2026.aroundapp.ui.dashboard.DashboardProofRow
import com.github.aroundteam2026.aroundapp.ui.dashboard.DashboardReservation
import com.github.aroundteam2026.aroundapp.ui.dashboard.DashboardReservationRow
import com.github.aroundteam2026.aroundapp.ui.quest.create.CreateQuestUiState
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestTextFields
import com.github.aroundteam2026.aroundapp.ui.quest.create.validateQuestText
import com.github.aroundteam2026.aroundapp.ui.review.ReviewProofContent
import com.github.aroundteam2026.aroundapp.ui.review.ReviewProofStatus
import com.github.aroundteam2026.aroundapp.ui.review.ReviewProofUiState
import com.github.aroundteam2026.aroundapp.ui.theme.AroundButton
import com.github.aroundteam2026.aroundapp.ui.theme.AroundSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the venue's practice quest stands; [number] is the step the banner shows. */
enum class VenuePracticeStep(val number: Int, @param:StringRes val text: Int) {
  /** The quest form. */
  CREATE(1, R.string.practice_venue_create),
  /** Published; a practice party books it in a moment. */
  PUBLISHED(2, R.string.practice_venue_published),
  /** The booking waits for an answer on the dashboard. */
  BOOKED(2, R.string.practice_venue_booked),
  /** Approved; the party sends its proof in a moment. */
  APPROVED(3, R.string.practice_venue_approved),
  /** The proof waits on the dashboard. */
  PROOF(3, R.string.practice_venue_proof),
  /** The proof is open for review. */
  REVIEW(4, R.string.practice_venue_review),
  /** Approved or rejected, and "Finish" ends the practice. */
  DONE(4, R.string.practice_venue_done),
}

/**
 * The venue practice's state: its [step], the quest typed in the form, whether the booking was
 * [declined] once, and the reason the proof was rejected for, if it was.
 */
data class VenuePracticeState(
    val step: VenuePracticeStep = VenuePracticeStep.CREATE,
    val title: String = "",
    val description: String = "",
    val requirements: String = "",
    val declined: Boolean = false,
    val rejectReason: String? = null,
    val bookedAt: Long = 0L,
) {
  /** Whether the quest can be published: every field valid, as in the real form. */
  val canPublish: Boolean
    get() =
        validateQuestText(title, QuestLimits.TITLE_MAX_LENGTH) == null &&
            validateQuestText(description, QuestLimits.DESCRIPTION_MAX_LENGTH) == null &&
            validateQuestText(requirements, QuestLimits.REQUIREMENTS_MAX_LENGTH) == null
}

/**
 * Plays a venue's first quest: writing it, approving the party that books it and reviewing its
 * proof, with a practice party that acts on its own after [replyDelayMs]. Nothing is written
 * anywhere, so it also works offline. The form starts with [description] and [requirements] filled
 * in, so only the title has to be typed.
 */
class VenuePracticeViewModel(
    description: String = "",
    requirements: String = "",
    private val replyDelayMs: Long = PRACTICE_REPLY_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
  private val _state =
      MutableStateFlow(VenuePracticeState(description = description, requirements = requirements))
  val state: StateFlow<VenuePracticeState> = _state.asStateFlow()

  fun title(text: String) = edit { it.copy(title = text) }

  fun description(text: String) = edit { it.copy(description = text) }

  fun requirements(text: String) = edit { it.copy(requirements = text) }

  /** Publishes the quest; a practice party books it a moment later. */
  fun publish() {
    if (!_state.value.canPublish) return
    if (move(VenuePracticeStep.CREATE, VenuePracticeStep.PUBLISHED)) {
      viewModelScope.launch {
        delay(replyDelayMs)
        _state.update { it.copy(bookedAt = clock()) }
        move(VenuePracticeStep.PUBLISHED, VenuePracticeStep.BOOKED)
      }
    }
  }

  /** Approves the booking; the party sends its proof a moment later. */
  fun approve() {
    if (move(VenuePracticeStep.BOOKED, VenuePracticeStep.APPROVED)) {
      viewModelScope.launch {
        delay(replyDelayMs)
        move(VenuePracticeStep.APPROVED, VenuePracticeStep.PROOF)
      }
    }
  }

  /** Declining would end the practice early, so it only says to approve instead. */
  fun decline() {
    if (_state.value.step == VenuePracticeStep.BOOKED) _state.update { it.copy(declined = true) }
  }

  fun openProof() {
    move(VenuePracticeStep.PROOF, VenuePracticeStep.REVIEW)
  }

  fun approveProof() {
    move(VenuePracticeStep.REVIEW, VenuePracticeStep.DONE)
  }

  fun rejectProof(reason: String) {
    if (reason.isBlank() || _state.value.step != VenuePracticeStep.REVIEW) return
    _state.update { it.copy(step = VenuePracticeStep.DONE, rejectReason = reason) }
  }

  /** Back from the open proof to the dashboard. */
  fun back() {
    move(VenuePracticeStep.REVIEW, VenuePracticeStep.PROOF)
  }

  private fun edit(change: (VenuePracticeState) -> VenuePracticeState) {
    if (_state.value.step == VenuePracticeStep.CREATE) _state.update(change)
  }

  private fun move(from: VenuePracticeStep, to: VenuePracticeStep): Boolean {
    if (_state.value.step != from) return false
    _state.update { it.copy(step = to) }
    return true
  }
}

/**
 * The venue's practice: the real quest fields, dashboard rows and proof review, played with a
 * practice party under a [PracticeFrame]. [onDone] ends it, from "Leave" or "Finish".
 */
@Composable
internal fun VenuePractice(
    onDone: () -> Unit,
    description: String = stringResource(R.string.practice_venue_quest_description),
    requirements: String = stringResource(R.string.practice_venue_quest_requirements),
    model: VenuePracticeViewModel =
        viewModel(key = "venue-practice") { VenuePracticeViewModel(description, requirements) },
) {
  val state by model.state.collectAsStateWithLifecycle()
  val step = state.step
  val explorer = stringResource(R.string.practice_explorer_name)
  BackHandler(enabled = step == VenuePracticeStep.REVIEW) { model.back() }
  PracticeFrame(
      step = step.number,
      text =
          stringResource(
              if (step == VenuePracticeStep.BOOKED && state.declined) {
                R.string.practice_venue_decline_hint
              } else step.text
          ),
      finished = step == VenuePracticeStep.DONE,
      onEnd = onDone,
  ) {
    when (step) {
      VenuePracticeStep.CREATE -> QuestForm(state, model)
      VenuePracticeStep.REVIEW,
      VenuePracticeStep.DONE ->
          ReviewProofContent(
              ReviewProofUiState(
                  status = ReviewProofStatus.LOADED,
                  explorerName = explorer,
                  partySize = PRACTICE_PARTY_SIZE,
                  sentAt = state.bookedAt,
                  questTitle = state.title,
                  requirements = state.requirements,
                  reward = Reward.FreeItem(stringResource(R.string.practice_reward), null),
                  proof = Proof.Text(stringResource(R.string.practice_proof_answer)),
                  proofStatus =
                      when {
                        step != VenuePracticeStep.DONE -> CompletionStatus.PENDING
                        state.rejectReason != null -> CompletionStatus.REJECTED
                        else -> CompletionStatus.APPROVED
                      },
                  rejectReason = state.rejectReason,
                  answered = step == VenuePracticeStep.DONE,
              ),
              onApprove = model::approveProof,
              onReject = model::rejectProof,
              onRetry = {},
              onBack = model::back,
          )
      else -> Dashboard(state, explorer, model)
    }
  }
}

/** The real quest fields, then "Publish practice quest". */
@Composable
private fun QuestForm(state: VenuePracticeState, model: VenuePracticeViewModel) {
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(AroundSpacing.ScreenHorizontal),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Large),
    ) {
      Text(
          stringResource(R.string.create_quest_heading),
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
      )
      QuestTextFields(
          CreateQuestUiState(
              title = state.title,
              description = state.description,
              requirements = state.requirements,
              titleTouched = state.title.isNotEmpty(),
              descriptionTouched = true,
              requirementsTouched = true,
              proofType = ProofType.TEXT,
          ),
          onTitleChange = model::title,
          onDescriptionChange = model::description,
          onRequirementsChange = model::requirements,
      )
      AroundButton(
          stringResource(R.string.practice_venue_publish),
          onClick = model::publish,
          enabled = state.canPublish,
          modifier = Modifier.testTag(C.Tag.PRACTICE_PUBLISH),
      )
    }
  }
}

/** The dashboard's rows for the practice party: its booking, then its proof. */
@Composable
private fun Dashboard(state: VenuePracticeState, explorer: String, model: VenuePracticeViewModel) {
  val step = state.step
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(AroundSpacing.ScreenHorizontal),
        verticalArrangement = Arrangement.spacedBy(AroundSpacing.Medium),
    ) {
      Text(
          stringResource(
              when (step) {
                VenuePracticeStep.PROOF -> R.string.dashboard_proofs_to_review
                VenuePracticeStep.APPROVED -> R.string.dashboard_upcoming
                else -> R.string.dashboard_needs_answer
              }
          ),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
      )
      when (step) {
        VenuePracticeStep.PUBLISHED ->
            Text(
                stringResource(R.string.dashboard_empty_title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        VenuePracticeStep.PROOF ->
            DashboardProofRow(
                DashboardProof(
                    completionId = PRACTICE_PROOF_ID,
                    explorerName = explorer,
                    questTitle = state.title,
                    partySize = PRACTICE_PARTY_SIZE,
                    proofType = ProofType.TEXT,
                    sentAt = state.bookedAt,
                ),
                onOpen = model::openProof,
            )
        else ->
            DashboardReservationRow(
                DashboardReservation(
                    reservationId = PRACTICE_BOOKING_ID,
                    questTitle = state.title,
                    explorerName = explorer,
                    partySize = PRACTICE_PARTY_SIZE,
                    requestedAt = state.bookedAt,
                    approved = step == VenuePracticeStep.APPROVED,
                ),
                onDecline = model::decline,
                onApprove = model::approve,
            )
      }
    }
  }
}

private const val PRACTICE_PARTY_SIZE = 2
private const val PRACTICE_BOOKING_ID = "practice-booking"
private const val PRACTICE_PROOF_ID = "practice-proof"
