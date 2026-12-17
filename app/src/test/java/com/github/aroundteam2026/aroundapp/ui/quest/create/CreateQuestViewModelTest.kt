// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchResult
import com.github.aroundteam2026.aroundapp.model.address.AddressSuggestion
import com.github.aroundteam2026.aroundapp.model.address.FakeAddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.common.boundsWithin
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_SIZE
import com.github.aroundteam2026.aroundapp.model.quest.DiscountUnit
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.FlakyVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.SaveState
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_DESCRIPTION
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_REQUIREMENTS
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_TITLE
import com.github.aroundteam2026.aroundapp.ui.venue.AddressSearchController
import com.github.aroundteam2026.aroundapp.ui.venue.AddressSearchStatus
import com.github.aroundteam2026.aroundapp.ui.venue.AddressSearchUiState
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CreateQuestViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private lateinit var viewModel: CreateQuestViewModel
  private val quests = FakeQuestRepository(now = { SAVED_AT })
  private val state
    get() = viewModel.uiState.value

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    viewModel = newViewModel()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /**
   * A form for the signed-in [VENUE_ID], whose venue is read from [venues], saved to
   * [questRepository] and dated by [clock].
   */
  private fun newViewModel(
      venues: VenueRepository = FakeVenueRepository(),
      questRepository: QuestRepository = quests,
      clock: Clock = Clock.systemUTC(),
      addresses: AddressSearchRepository = FakeAddressSearchRepository(),
  ) = CreateQuestViewModel(FakeAuthRepository(VENUE_ID), venues, questRepository, addresses, clock)

  /** A form whose signed-in venue is placed and loaded, saving to [questRepository]. */
  private fun newLoadedViewModel(
      questRepository: QuestRepository = quests,
      clock: Clock = Clock.systemUTC(),
      addresses: AddressSearchRepository = FakeAddressSearchRepository(),
  ): CreateQuestViewModel {
    viewModel =
        newViewModel(FakeVenueRepository(listOf(venue(50))), questRepository, clock, addresses)
    loadVenue()
    return viewModel
  }

  /** A form whose signed-in venue has [radiusMeters]; its radius is not loaded yet. */
  private fun newViewModelWithVenueRadius(radiusMeters: Int) =
      newViewModel(FakeVenueRepository(listOf(venue(radiusMeters))))

  private fun venue(radiusMeters: Int): Venue =
      testVenue(id = VENUE_ID).copy(radiusMeters = radiusMeters)

  /** Runs the venue load started when the form opened. */
  private fun loadVenue() = dispatcher.scheduler.runCurrent()

  /** One field of the form: how to edit it, read its error, and its limit. */
  private class Field(
      val name: String,
      val update: (CreateQuestViewModel, String) -> Unit,
      val error: (CreateQuestUiState) -> QuestTextError?,
      val maxLength: Int,
  )

  private val fields =
      listOf(
          Field(
              "title",
              CreateQuestViewModel::updateTitle,
              { it.titleError },
              QuestLimits.TITLE_MAX_LENGTH,
          ),
          Field(
              "description",
              CreateQuestViewModel::updateDescription,
              { it.descriptionError },
              QuestLimits.DESCRIPTION_MAX_LENGTH,
          ),
          Field(
              "requirements",
              CreateQuestViewModel::updateRequirements,
              { it.requirementsError },
              QuestLimits.REQUIREMENTS_MAX_LENGTH,
          ),
      )

  @Test
  fun initialFormIsEmptyShowsNoErrorsAndCannotBeSubmitted() {
    assertEquals(CreateQuestUiState(), state)
    fields.forEach { assertNull(it.name, it.error(state)) }
    assertFalse(state.canSubmit)
  }

  @Test
  fun updatesKeepTheTypedTextUntrimmed() {
    viewModel.updateTitle("  Fox ")
    viewModel.updateDescription("Desc\n")
    viewModel.updateRequirements(" Req")
    assertEquals("  Fox ", state.title)
    assertEquals("Desc\n", state.description)
    assertEquals(" Req", state.requirements)
  }

  @Test
  fun validFormCanBeSubmitted() {
    viewModel.fillValid()
    fields.forEach { assertNull(it.name, it.error(state)) }
    assertTrue(state.canSubmit)
  }

  @Test
  fun emptyOrWhitespaceFieldIsBlankOnceEdited() {
    fields.forEach { field ->
      viewModel.fillValid()
      listOf("", " \t\n ").forEach { value ->
        field.update(viewModel, value)
        assertEquals(field.name, QuestTextError.BLANK, field.error(state))
        assertFalse(field.name, state.canSubmit)
      }
    }
  }

  @Test
  fun untouchedBlankFieldShowsNoErrorButBlocksSubmit() {
    viewModel.updateTitle("Find the hidden fox")
    assertNull(state.descriptionError)
    assertNull(state.requirementsError)
    assertFalse(state.canSubmit)
  }

  @Test
  fun fieldAtItsLimitIsValid() {
    fields.forEach { field ->
      viewModel.fillValid()
      field.update(viewModel, "a".repeat(field.maxLength))
      assertNull(field.name, field.error(state))
      assertTrue(field.name, state.canSubmit)
    }
  }

  @Test
  fun fieldOverItsLimitIsTooLong() {
    fields.forEach { field ->
      viewModel.fillValid()
      field.update(viewModel, "a".repeat(field.maxLength + 1))
      assertEquals(field.name, QuestTextError.TOO_LONG, field.error(state))
      assertFalse(field.name, state.canSubmit)
    }
  }

  @Test
  fun surroundingWhitespaceDoesNotCountTowardsTheLimit() {
    fields.forEach { field ->
      viewModel.fillValid()
      field.update(viewModel, "  " + "a".repeat(field.maxLength) + " \n")
      assertNull(field.name, field.error(state))
      assertTrue(field.name, state.canSubmit)
    }
  }

  @Test
  fun tooLongShowsBeforeTheFieldIsTouched() {
    val state = CreateQuestUiState(title = "a".repeat(QuestLimits.TITLE_MAX_LENGTH + 1))
    assertEquals(QuestTextError.TOO_LONG, state.titleError)
  }

  @Test
  fun completionRulesDefaultToAPhotoAtTheDefaultRadiusForASoloVisitOfAtLeastOne() {
    loadVenue()
    assertEquals(ProofType.PHOTO, state.proofType)
    assertEquals(QuestLimits.DEFAULT_RADIUS_METERS, state.radiusMeters)
    assertEquals(QuestLimits.DEFAULT_RADIUS_METERS, state.selectedRadiusPreset)
    assertFalse(state.customRadius)
    assertEquals(QuestLimits.MIN_PARTY_SIZE, state.minPartySize)
    assertFalse(state.exactPartySize)
  }

  @Test
  fun updateProofTypeSelectsIt() {
    viewModel.updateProofType(ProofType.TEXT)
    assertEquals(ProofType.TEXT, state.proofType)
    viewModel.updateProofType(ProofType.PHOTO)
    assertEquals(ProofType.PHOTO, state.proofType)
  }

  @Test
  fun radiusStartsAtTheVenuesPresetRadius() {
    viewModel = newViewModelWithVenueRadius(100)
    loadVenue()
    assertEquals(100, state.radiusMeters)
    assertEquals(100, state.selectedRadiusPreset)
    assertFalse(state.customRadius)
  }

  @Test
  fun venueRadiusThatIsNotAPresetIsShownAsCustom() {
    viewModel = newViewModelWithVenueRadius(73)
    loadVenue()
    assertEquals(73, state.radiusMeters)
    assertTrue(state.customRadius)
    assertNull(state.selectedRadiusPreset)
  }

  @Test
  fun venueRadiusDoesNotOverwriteARadiusAlreadyChosenButItsLocationLoads() {
    viewModel = newViewModelWithVenueRadius(100)
    viewModel.selectRadiusPreset(25)
    loadVenue()
    assertEquals(25, state.radiusMeters)
    assertEquals(venue(100).location, state.venueLocation)
  }

  @Test
  fun venueLocationIsUnknownUntilTheVenueLoads() {
    viewModel = newViewModelWithVenueRadius(100)
    assertNull(state.venueLocation)
    loadVenue()
    assertEquals(venue(100).location, state.venueLocation)
  }

  @Test
  fun radiusStaysAtTheDefaultWhenNoVenueIsSignedIn() {
    viewModel =
        CreateQuestViewModel(
            FakeAuthRepository(),
            FakeVenueRepository(listOf(venue(100))),
            quests,
            FakeAddressSearchRepository(),
        )
    loadVenue()
    assertEquals(QuestLimits.DEFAULT_RADIUS_METERS, state.radiusMeters)
  }

  /** runTest fails on an uncaught exception, so the load must catch the failure. */
  @Test
  fun radiusStaysAtTheDefaultWhenTheVenueCannotBeRead() =
      runTest(dispatcher) {
        val failing =
            object : VenueRepository by FakeVenueRepository(listOf(venue(100))) {
              override suspend fun getVenue(venueId: String): Venue? = throw IOException("offline")
            }
        viewModel = newViewModel(failing)
        runCurrent()
        assertEquals(QuestLimits.DEFAULT_RADIUS_METERS, state.radiusMeters)
      }

  @Test
  fun aVenueThatCannotBeReadBlocksSavingUntilARetryLoadsIt() {
    viewModel = newViewModel(FlakyVenueRepository(failures = 1, venue(OFFLINE_VENUE_RADIUS)))
    loadVenue()
    viewModel.fillValid()
    viewModel.selectRadiusPreset(RadiusPreset.INSIDE.meters)
    assertTrue(state.venueLoadFailed)
    assertFalse(state.canSave)

    viewModel.retryVenue()
    loadVenue()

    assertFalse(state.venueLoadFailed)
    assertTrue(state.canSave)
    assertEquals(RadiusPreset.INSIDE.meters, state.radiusMeters)
  }

  @Test
  fun aRetryKeepsTheFailureShownUntilItFailsToo() {
    viewModel = newViewModel(FlakyVenueRepository(failures = 2, venue(OFFLINE_VENUE_RADIUS)))
    loadVenue()

    viewModel.retryVenue()
    assertTrue(state.venueLoadFailed)
    assertTrue(state.retryingVenue)
    loadVenue()

    assertTrue(state.venueLoadFailed)
    assertFalse(state.retryingVenue)
  }

  @Test
  fun retryingDoesNothingOnceTheVenueIsLoaded() {
    val venues = FlakyVenueRepository(failures = 0, venue(OFFLINE_VENUE_RADIUS))
    viewModel = newViewModel(venues)
    loadVenue()
    val readsBefore = venues.reads

    viewModel.retryVenue()
    loadVenue()

    assertEquals(readsBefore, venues.reads)
  }

  @Test
  fun aSecondRetryWhileTheFirstRunsReadsTheVenueOnce() {
    val venues = FlakyVenueRepository(failures = 1, venue(OFFLINE_VENUE_RADIUS))
    viewModel = newViewModel(venues)
    loadVenue()
    val readsBefore = venues.reads

    viewModel.retryVenue()
    viewModel.retryVenue()
    loadVenue()

    assertEquals(readsBefore + 1, venues.reads)
  }

  @Test
  fun selectingAPresetSetsItsRadiusAndLeavesCustom() {
    viewModel.selectCustomRadius()
    viewModel.updateRadius(130)
    viewModel.selectRadiusPreset(25)
    assertEquals(25, state.radiusMeters)
    assertEquals(25, state.selectedRadiusPreset)
    assertFalse(state.customRadius)
  }

  @Test
  fun customKeepsTheCurrentRadiusAndDeselectsThePreset() {
    viewModel.selectRadiusPreset(100)
    viewModel.selectCustomRadius()
    assertEquals(100, state.radiusMeters)
    assertTrue(state.customRadius)
    assertNull(state.selectedRadiusPreset)
  }

  @Test
  fun radiusWithinTheLimitsIsKept() {
    listOf(QuestLimits.MIN_RADIUS_METERS, 120, QuestLimits.MAX_RADIUS_METERS).forEach {
      viewModel.updateRadius(it)
      assertEquals(it, state.radiusMeters)
    }
  }

  @Test
  fun radiusOutsideTheLimitsIsClamped() {
    viewModel.updateRadius(QuestLimits.MIN_RADIUS_METERS - 1)
    assertEquals(QuestLimits.MIN_RADIUS_METERS, state.radiusMeters)
    viewModel.updateRadius(QuestLimits.MAX_RADIUS_METERS + 1)
    assertEquals(QuestLimits.MAX_RADIUS_METERS, state.radiusMeters)
  }

  @Test
  fun partySizeStepsUpAndDownByOne() {
    viewModel.incrementPartySize()
    viewModel.incrementPartySize()
    assertEquals(QuestLimits.MIN_PARTY_SIZE + 2, state.minPartySize)
    viewModel.decrementPartySize()
    assertEquals(QuestLimits.MIN_PARTY_SIZE + 1, state.minPartySize)
  }

  @Test
  fun partySizeNeverGoesBelowTheMinimum() {
    viewModel.decrementPartySize()
    assertEquals(QuestLimits.MIN_PARTY_SIZE, state.minPartySize)
  }

  @Test
  fun partySizeStopsAtMaxPartySize() {
    repeat(MAX_PARTY_SIZE + 1) { viewModel.incrementPartySize() }
    assertEquals(MAX_PARTY_SIZE, state.minPartySize)
  }

  @Test
  fun updateExactPartySizeSetsIt() {
    viewModel.updateExactPartySize(true)
    assertTrue(state.exactPartySize)
    viewModel.updateExactPartySize(false)
    assertFalse(state.exactPartySize)
  }

  @Test
  fun completionRulesDoNotChangeWhetherTheFormCanBeSubmitted() {
    viewModel.updateProofType(ProofType.TEXT)
    viewModel.selectCustomRadius()
    viewModel.updateRadius(QuestLimits.MAX_RADIUS_METERS)
    viewModel.incrementPartySize()
    viewModel.updateExactPartySize(true)
    assertFalse(state.canSubmit)
    viewModel.fillValid()
    assertTrue(state.canSubmit)
  }

  @Test
  fun switchingRewardTypeKeepsWhatWasTyped() {
    viewModel.selectRewardType(RewardType.FREE_ITEM)
    viewModel.updateRewardItemName("Coffee ")
    viewModel.updateRewardSpecifics("Any size")
    viewModel.selectRewardType(RewardType.OTHER)
    viewModel.updateRewardDescription("A tour")
    viewModel.selectRewardType(RewardType.FREE_ITEM)
    assertEquals(
        RewardFormState(
            type = RewardType.FREE_ITEM,
            itemName = "Coffee ",
            itemSpecifics = "Any size",
            description = "A tour",
            itemNameTouched = true,
            descriptionTouched = true,
        ),
        state.reward,
    )
  }

  @Test
  fun discountEditsSetTheAmountAsTypedAndItsUnit() {
    viewModel.updateDiscountAmount("12,5 ")
    viewModel.updateDiscountUnit(DiscountUnit.CHF)
    assertEquals("12,5 ", state.reward.discountAmount)
    assertTrue(state.reward.discountAmountTouched)
    assertEquals(DiscountUnit.CHF, state.reward.discountUnit)
  }

  @Test
  fun expiryBeforeTodayIsInThePastButTodayIsNot() {
    val today = LocalDate.of(2026, 10, 12)
    val clock = Clock.fixed(today.atTime(23, 59).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    viewModel = newViewModel(clock = clock)

    viewModel.updateExpiryDate(today.minusDays(1))
    assertTrue(state.reward.expiryInPast)
    viewModel.updateExpiryDate(today)
    assertEquals(today, state.reward.expiryDate)
    assertFalse(state.reward.expiryInPast)
    viewModel.updateExpiryDate(null)
    assertNull(state.reward.expiryDate)
  }

  @Test
  fun anIncompleteRewardBlocksSubmitUntilItIsFilledIn() {
    viewModel.fillValid()
    viewModel.selectRewardType(RewardType.OTHER)
    assertFalse(state.canSubmit)
    viewModel.updateRewardDescription("A tour")
    assertTrue(state.canSubmit)
  }

  @Test
  fun submitSavesTheTrimmedFormAsAnActiveQuestOfTheVenue() =
      runTest(dispatcher) {
        val today = LocalDate.of(2026, 10, 12)
        newLoadedViewModel(clock = Clock.fixed(today.atStartOfDay(ZONE).toInstant(), ZONE))
        viewModel.updateTitle(" $VALID_TITLE ")
        viewModel.updateDescription(" $VALID_DESCRIPTION ")
        viewModel.updateRequirements(" $VALID_REQUIREMENTS ")
        viewModel.updateProofType(ProofType.TEXT)
        viewModel.selectRadiusPreset(100)
        viewModel.incrementPartySize()
        viewModel.updateExactPartySize(true)
        viewModel.selectRewardType(RewardType.OTHER)
        viewModel.updateRewardDescription(" A tour ")
        viewModel.updateExpiryDate(today)

        viewModel.submit()
        runCurrent()

        assertEquals(SaveState.Saved("quest-1"), state.saveState)
        val endOfToday = today.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli()
        assertEquals(
            Quest(
                id = "quest-1",
                venueId = VENUE_ID,
                radiusMeters = 100,
                title = VALID_TITLE,
                description = VALID_DESCRIPTION,
                requirements = VALID_REQUIREMENTS,
                proofType = ProofType.TEXT,
                minPartySize = 2,
                exactPartySize = true,
                reward = Reward.Other("A tour", endOfToday),
                status = QuestStatus.ACTIVE,
                createdAt = SAVED_AT,
                updatedAt = SAVED_AT,
            ),
            quests.getQuest("quest-1"),
        )
      }

  @Test
  fun aQuestPlacedElsewhereIsSavedThereAndOneAtTheVenueWithoutALocation() =
      runTest(dispatcher) {
        newLoadedViewModel()
        viewModel.fillValid()
        viewModel.placeElsewhere()
        viewModel.pickAddress(MONTBENON)
        viewModel.submit()
        runCurrent()
        assertEquals(MONTBENON.location, quests.getQuest("quest-1")?.location)

        newLoadedViewModel()
        viewModel.fillValid()
        viewModel.placeElsewhere()
        viewModel.moveQuest(MONTBENON.location)
        viewModel.placeAtVenue()
        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Saved("quest-2"), state.saveState)
        assertNull(quests.getQuest("quest-2")?.location)
      }

  @Test
  fun aSavedQuestIsNotSavedAgain() =
      runTest(dispatcher) {
        newLoadedViewModel()
        viewModel.fillValid()
        viewModel.submit()
        runCurrent()
        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Saved("quest-1"), state.saveState)
        assertNull(quests.getQuest("quest-2"))
      }

  @Test
  fun aSaveInProgressBlocksAnotherUntilItEnds() =
      runTest(dispatcher) {
        val answer = CompletableDeferred<Result<String>>()
        var calls = 0
        val slow =
            object : QuestRepository by quests {
              override suspend fun createQuest(quest: Quest): Result<String> {
                calls++
                return answer.await()
              }
            }
        newLoadedViewModel(slow)
        viewModel.fillValid()

        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Saving, state.saveState)
        assertFalse(state.canSave)
        viewModel.submit()
        answer.complete(Result.success("quest-9"))
        runCurrent()

        assertEquals(1, calls)
        assertEquals(SaveState.Saved("quest-9"), state.saveState)
      }

  @Test
  fun clearingTheSaveErrorForgetsOnlyAFailedSave() =
      runTest(dispatcher) {
        newLoadedViewModel()
        viewModel.fillValid()
        quests.forcedFailure = IOException("offline")
        viewModel.submit()
        runCurrent()
        viewModel.clearSaveError()
        assertEquals(SaveState.Idle, state.saveState)

        quests.forcedFailure = null
        viewModel.submit()
        runCurrent()
        viewModel.clearSaveError()
        assertEquals(SaveState.Saved("quest-1"), state.saveState)
      }

  @Test
  fun editsWhileSavingAreIgnored() =
      runTest(dispatcher) {
        val answer = CompletableDeferred<Result<String>>()
        newLoadedViewModel(
            object : QuestRepository by quests {
              override suspend fun createQuest(quest: Quest): Result<String> = answer.await()
            }
        )
        viewModel.fillValid()
        viewModel.submit()
        runCurrent()
        val saving = state

        viewModel.updateTitle("Another title")
        viewModel.incrementPartySize()
        viewModel.selectRewardType(RewardType.OTHER)
        assertEquals(saving, state)

        answer.complete(Result.failure(IOException("offline")))
        runCurrent()
        viewModel.updateTitle("Another title")
        assertEquals("Another title", state.title)
      }

  @Test
  fun aFailedSaveKeepsTheFormAndCanBeRetried() =
      runTest(dispatcher) {
        newLoadedViewModel()
        viewModel.fillValid()
        viewModel.incrementPartySize()
        viewModel.selectRewardType(RewardType.OTHER)
        viewModel.updateRewardDescription("A tour")
        val before = state
        quests.forcedFailure = IOException("offline")
        viewModel.submit()
        runCurrent()
        assertEquals(before.copy(saveState = SaveState.Failed), state)
        assertTrue(state.canSave)

        quests.forcedFailure = null
        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Saved("quest-1"), state.saveState)
      }

  /** runTest fails on an uncaught exception, so the save must catch it. */
  @Test
  fun aRepositoryThatThrowsFailsTheSave() =
      runTest(dispatcher) {
        val throwing =
            object : QuestRepository by quests {
              override suspend fun createQuest(quest: Quest): Result<String> =
                  throw IOException("offline")
            }
        newLoadedViewModel(throwing)
        viewModel.fillValid()
        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Failed, state.saveState)
      }

  @Test
  fun nothingIsSavedBeforeTheVenueLoads() =
      runTest(dispatcher) {
        viewModel = newViewModelWithVenueRadius(50)
        viewModel.fillValid()
        assertFalse(state.canSave)
        viewModel.submit()
        assertNothingSaved()
      }

  @Test
  fun nothingIsSavedForAVenueNotPlacedOnTheMap() =
      runTest(dispatcher) {
        viewModel =
            newViewModel(FakeVenueRepository(listOf(testVenue(id = VENUE_ID, location = null))))
        loadVenue()
        viewModel.fillValid()
        assertFalse(state.canSave)
        viewModel.submit()
        assertNothingSaved()
      }

  @Test
  fun anIncompleteFormShowsEveryMissingFieldAndLeadsToTheFirstWithoutSaving() =
      runTest(dispatcher) {
        newLoadedViewModel()
        val invalid = collectInvalidFields()
        assertFalse(state.canSave)
        assertTrue(state.saveEnabled)
        assertNull(state.titleError)

        viewModel.submit()

        assertEquals(QuestTextError.BLANK, state.titleError)
        assertEquals(QuestTextError.BLANK, state.descriptionError)
        assertEquals(QuestTextError.BLANK, state.requirementsError)
        assertEquals(listOf(QuestFormField.TITLE), invalid)
        assertNothingSaved()
      }

  @Test
  fun eachTapLeadsToTheFirstFieldStillInvalid() =
      runTest(dispatcher) {
        newLoadedViewModel()
        val invalid = collectInvalidFields()
        viewModel.submit()
        viewModel.updateTitle(VALID_TITLE)
        viewModel.updateDescription(VALID_DESCRIPTION)
        viewModel.submit()

        assertEquals(listOf(QuestFormField.TITLE, QuestFormField.REQUIREMENTS), invalid)
        assertNothingSaved()
      }

  @Test
  fun aCompleteFormLeadsToNoField() =
      runTest(dispatcher) {
        newLoadedViewModel()
        val invalid = collectInvalidFields()
        viewModel.fillValid()
        viewModel.submit()
        runCurrent()

        assertEquals(SaveState.Saved("quest-1"), state.saveState)
        assertEquals(emptyList<QuestFormField>(), invalid)
      }

  /** What [CreateQuestViewModel.invalidField] sends from now on, as it is sent. */
  private fun TestScope.collectInvalidFields(): List<QuestFormField> {
    val fields = mutableListOf<QuestFormField>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.invalidField.toList(fields)
    }
    return fields
  }

  /** Runs what the last submit started, and checks that it saved nothing. */
  private suspend fun assertNothingSaved() {
    dispatcher.scheduler.runCurrent()
    assertEquals(SaveState.Idle, state.saveState)
    assertNull(quests.getQuest("quest-1"))
  }

  @Test
  fun aPastExpiryLeftFromAnotherRewardDoesNotBlockSavingNoReward() =
      runTest(dispatcher) {
        val today = LocalDate.of(2026, 10, 12)
        val clock = MovableClock(today.atTime(23, 59).atZone(ZONE).toInstant())
        newLoadedViewModel(clock = clock)
        viewModel.fillValid()
        viewModel.selectRewardType(RewardType.OTHER)
        viewModel.updateExpiryDate(today)
        viewModel.selectRewardType(null)

        clock.instant = clock.instant.plusSeconds(120)
        viewModel.submit()
        runCurrent()

        assertEquals(SaveState.Saved("quest-1"), state.saveState)
        assertNull(quests.getQuest("quest-1")?.reward)
      }

  @Test
  fun anExpiryThatPassedSincePickingItBlocksTheSave() =
      runTest(dispatcher) {
        val today = LocalDate.of(2026, 10, 12)
        val clock = MovableClock(today.atTime(23, 59).atZone(ZONE).toInstant())
        newLoadedViewModel(clock = clock)
        viewModel.fillValid()
        viewModel.selectRewardType(RewardType.OTHER)
        viewModel.updateRewardDescription("A tour")
        viewModel.updateExpiryDate(today)
        val invalid = collectInvalidFields()

        clock.instant = clock.instant.plusSeconds(120)
        viewModel.submit()
        runCurrent()

        assertTrue(state.reward.expiryInPast)
        assertEquals(listOf(QuestFormField.REWARD_EXPIRY), invalid)
        assertEquals(SaveState.Idle, state.saveState)
        assertNull(quests.getQuest("quest-1"))
      }

  @Test
  fun theQuestHappensAtTheVenueOnceItIsLoaded() {
    newLoadedViewModel()
    assertTrue(state.atVenue)
    assertEquals(VENUE_LOCATION, state.location)
    assertEquals(testVenue().name, state.venueName)
  }

  @Test
  fun aQuestPlacedElsewhereStartsAtTheVenueAndFollowsThePin() {
    newLoadedViewModel()
    viewModel.placeElsewhere()
    assertFalse(state.atVenue)
    assertEquals(VENUE_LOCATION, state.location)

    viewModel.moveQuest(MONTBENON.location)
    assertEquals(MONTBENON.location, state.location)
    // Choosing "Somewhere else" again keeps the spot
    viewModel.placeElsewhere()
    assertEquals(MONTBENON.location, state.location)
  }

  @Test
  fun thePinDoesNotMoveAQuestAtTheVenue() {
    newLoadedViewModel()
    viewModel.moveQuest(MONTBENON.location)
    assertTrue(state.atVenue)
    assertEquals(VENUE_LOCATION, state.location)
  }

  @Test
  fun placingTheQuestBackAtTheVenueForgetsItsSpotAndItsSearch() {
    newLoadedViewModel()
    viewModel.placeElsewhere()
    viewModel.pickAddress(MONTBENON)
    viewModel.updateAddressQuery("Esplanade")

    viewModel.placeAtVenue()

    assertTrue(state.atVenue)
    assertNull(state.questLocation)
    assertEquals(VENUE_LOCATION, state.location)
    assertEquals("", state.addressQuery)
    assertEquals(AddressSearchUiState(), state.addressSearch)
  }

  @Test
  fun anAddressIsSearchedAroundTheQuestOnceTypingPauses() =
      runTest(dispatcher) {
        val addresses = FakeAddressSearchRepository { AddressSearchResult.Found(listOf(MONTBENON)) }
        viewModel = newViewModel(FakeVenueRepository(listOf(venue(50))), addresses = addresses)
        loadVenue()
        viewModel.placeElsewhere()

        viewModel.updateAddressQuery("Esp")
        assertEquals(AddressSearchStatus.SEARCHING, state.addressSearch.status)
        advanceTimeBy(AddressSearchController.SEARCH_DELAY_MILLIS - 1)
        runCurrent()
        assertTrue(addresses.searches.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        val near = VENUE_LOCATION.boundsWithin(CreateQuestViewModel.SEARCH_AREA_METERS)
        assertEquals(listOf(FakeAddressSearchRepository.Search("Esp", near)), addresses.searches)
        assertEquals(AddressSearchUiState(listOf(MONTBENON)), state.addressSearch)
      }

  @Test
  fun aShortQueryIsOnlySearchedWithTheSearchKey() =
      runTest(dispatcher) {
        val addresses = FakeAddressSearchRepository()
        viewModel = newViewModel(FakeVenueRepository(listOf(venue(50))), addresses = addresses)
        loadVenue()
        viewModel.placeElsewhere()

        viewModel.updateAddressQuery("Es")
        advanceUntilIdle()
        assertTrue(addresses.searches.isEmpty())
        assertEquals(AddressSearchUiState(), state.addressSearch)

        viewModel.searchAddress()
        runCurrent()
        assertEquals(listOf("Es"), addresses.searches.map { it.query })
        assertEquals(AddressSearchStatus.NO_RESULTS, state.addressSearch.status)
      }

  @Test
  fun aBlankQueryIsNotSearched() =
      runTest(dispatcher) {
        val addresses = FakeAddressSearchRepository()
        viewModel = newViewModel(FakeVenueRepository(listOf(venue(50))), addresses = addresses)
        loadVenue()
        viewModel.updateAddressQuery("  ")
        viewModel.searchAddress()
        advanceUntilIdle()
        assertTrue(addresses.searches.isEmpty())
      }

  @Test
  fun pickingAnAddressMovesTheQuestThereAndShowsIt() {
    newLoadedViewModel()
    viewModel.placeElsewhere()
    viewModel.pickAddress(MONTBENON)
    assertEquals(MONTBENON.location, state.location)
    assertEquals(MONTBENON.address, state.addressQuery)
    assertEquals(AddressSearchUiState(), state.addressSearch)
  }

  @Test
  fun clearingTheAddressKeepsTheQuestWhereItIs() {
    newLoadedViewModel()
    viewModel.placeElsewhere()
    viewModel.pickAddress(MONTBENON)
    viewModel.clearAddress()
    assertEquals("", state.addressQuery)
    assertEquals(MONTBENON.location, state.location)
  }

  @Test
  fun aPinNeverMovedFromTheVenueSavesNoLocation() =
      runTest(dispatcher) {
        newLoadedViewModel()
        viewModel.fillValid()
        viewModel.placeElsewhere()
        viewModel.submit()
        runCurrent()
        assertEquals(SaveState.Saved("quest-1"), state.saveState)
        assertNull(quests.getQuest("quest-1")?.location)
      }

  @Test
  fun aSearchThatThrowsShowsAsFailed() =
      runTest(dispatcher) {
        newLoadedViewModel(addresses = FakeAddressSearchRepository { throw IOException("offline") })
        viewModel.placeElsewhere()
        viewModel.updateAddressQuery("Esplanade")
        advanceUntilIdle()
        assertEquals(AddressSearchStatus.FAILED, state.addressSearch.status)
      }

  @Test
  fun aSearchThatEndsDuringASaveStopsShowingAsRunning() =
      runTest(dispatcher) {
        val answer = CompletableDeferred<Result<String>>()
        val slow =
            object : QuestRepository by quests {
              override suspend fun createQuest(quest: Quest): Result<String> = answer.await()
            }
        val addresses = FakeAddressSearchRepository { AddressSearchResult.Found(listOf(MONTBENON)) }
        newLoadedViewModel(slow, addresses = addresses)
        viewModel.fillValid()
        viewModel.placeElsewhere()
        viewModel.updateAddressQuery("Esp")

        viewModel.submit()
        advanceTimeBy(AddressSearchController.SEARCH_DELAY_MILLIS + 1)
        assertEquals(SaveState.Saving, state.saveState)
        assertEquals(AddressSearchUiState(listOf(MONTBENON)), state.addressSearch)

        answer.complete(Result.failure(IOException("offline")))
        runCurrent()
        assertEquals(AddressSearchStatus.IDLE, state.addressSearch.status)
      }

  @Test
  fun theQuestCantMoveWhileItIsSaved() =
      runTest(dispatcher) {
        val answer = CompletableDeferred<Result<String>>()
        val slow =
            object : QuestRepository by quests {
              override suspend fun createQuest(quest: Quest): Result<String> = answer.await()
            }
        newLoadedViewModel(slow)
        viewModel.fillValid()
        viewModel.placeElsewhere()
        viewModel.submit()
        runCurrent()

        viewModel.moveQuest(MONTBENON.location)
        viewModel.pickAddress(MONTBENON)
        viewModel.updateAddressQuery("Esplanade")
        viewModel.placeAtVenue()

        assertEquals(VENUE_LOCATION, state.questLocation)
        assertEquals("", state.addressQuery)
      }

  @Test
  fun movingThePinFarFromThePickedAddressEmptiesTheField() {
    newLoadedViewModel()
    viewModel.placeElsewhere()
    viewModel.pickAddress(MONTBENON)

    // About 30 m away: the address still says where the quest is
    viewModel.moveQuest(Location(46.5210, 6.6270))
    assertEquals(MONTBENON.address, state.addressQuery)

    // Back at the venue, about 500 m away: it no longer does
    viewModel.moveQuest(VENUE_LOCATION)
    assertEquals("", state.addressQuery)
    assertEquals(VENUE_LOCATION, state.location)
  }

  /** A clock at [instant], which a test can move forward. */
  private class MovableClock(var instant: Instant) : Clock() {
    override fun getZone(): ZoneId = ZONE

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = instant
  }

  // #1065: whether closing the form asks first
  @Test
  fun aNewFormHasNoChanges() {
    newLoadedViewModel()

    assertFalse(state.hasChanges)
  }

  @Test
  fun typingIsAChangeAndPuttingItBackIsNot() {
    newLoadedViewModel()

    viewModel.updateTitle(VALID_TITLE)
    assertTrue(state.hasChanges)

    viewModel.updateTitle("")
    assertFalse(state.hasChanges)
  }

  @Test
  fun thePartySizeAndTheRewardAreChangesToo() {
    newLoadedViewModel()

    viewModel.incrementPartySize()
    assertTrue(state.hasChanges)
    viewModel.decrementPartySize()
    assertFalse(state.hasChanges)

    viewModel.selectRewardType(RewardType.FREE_ITEM)
    assertTrue(state.hasChanges)
  }

  // Save on an empty form only shows what's missing: there is still nothing to lose
  @Test
  fun savingAnEmptyFormIsNotAChange() {
    newLoadedViewModel()

    viewModel.submit()

    assertTrue(state.titleTouched)
    assertFalse(state.hasChanges)
  }

  // The venue's radius is the app's doing, even when it arrives after the venue started typing
  @Test
  fun theVenuesRadiusArrivingAfterAnEditIsNotAChange() {
    viewModel = newViewModelWithVenueRadius(73)
    viewModel.updateTitle(VALID_TITLE)
    viewModel.updateTitle("")

    loadVenue()

    assertEquals(73, state.radiusMeters)
    assertFalse(state.hasChanges)
  }

  private companion object {
    const val VENUE_ID = "venue-1"
    const val SAVED_AT = 5_000L
    /** A venue radius that is a preset, but not the default one. */
    val OFFLINE_VENUE_RADIUS = RadiusPreset.ON_THE_STREET.meters
    val ZONE: ZoneId = ZoneOffset.UTC
    val VENUE_LOCATION = testVenue().location!!
    val MONTBENON =
        AddressSuggestion("Esplanade de Montbenon", "1003 Lausanne", Location(46.5208, 6.6267))
  }
}
