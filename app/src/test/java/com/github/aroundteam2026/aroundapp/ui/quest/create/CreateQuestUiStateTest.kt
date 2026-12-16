// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import com.github.aroundteam2026.aroundapp.model.TEST_LOCATION
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.party.MAX_PARTY_SIZE
import com.github.aroundteam2026.aroundapp.model.party.hasExactPartySize
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.ui.SaveState
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_DESCRIPTION
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_REQUIREMENTS
import com.github.aroundteam2026.aroundapp.ui.quest.create.QuestFormFixtures.VALID_TITLE
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateQuestUiStateTest {
  @Test
  fun walkMinutesRoundUpAndNeverFallBelowOne() {
    assertEquals(1, CreateQuestUiState(radiusMeters = 20).walkMinutes)
    assertEquals(1, CreateQuestUiState(radiusMeters = 80).walkMinutes)
    assertEquals(2, CreateQuestUiState(radiusMeters = 81).walkMinutes)
    assertEquals(3, CreateQuestUiState(radiusMeters = 200).walkMinutes)
  }

  @Test
  fun filledWithAQuestShowsItsValuesWithoutErrors() {
    val quest =
        testQuest(proofType = ProofType.TEXT, minPartySize = 4, reward = Reward.Other("A tour"))
            .copy(radiusMeters = 75, exactPartySize = true)
    val form = CreateQuestUiState().filledWith(quest, ZoneOffset.UTC, LocalDate.of(2026, 11, 9))

    assertEquals(quest.title, form.title)
    assertEquals(quest.description, form.description)
    assertEquals(quest.requirements, form.requirements)
    assertEquals(ProofType.TEXT, form.proofType)
    assertEquals(75, form.radiusMeters)
    // 75 m is no preset, so the slider shows
    assertTrue(form.customRadius)
    assertEquals(4, form.minPartySize)
    assertTrue(form.exactPartySize)
    assertEquals(RewardType.OTHER, form.reward.type)
    assertNull(form.titleError)
    assertTrue(form.canSubmit)
  }

  // #1101: at the maximum, "At least" would mean the same as "Exactly"
  @Test
  fun atTheMaximumThePartySizeIsExactAndAtLeastCantBeChosen() {
    val atMax = CreateQuestUiState(minPartySize = MAX_PARTY_SIZE, exactPartySize = false)
    assertTrue(atMax.partySizeExact)
    assertFalse(atMax.canChooseAtLeast)

    // One below, the venue's own choice holds again
    val below = atMax.copy(minPartySize = MAX_PARTY_SIZE - 1)
    assertFalse(below.partySizeExact)
    assertTrue(below.canChooseAtLeast)
  }

  @Test
  fun aQuestSavedAtTheMaximumKeepsTheVenuesChoice() {
    val atMax = CreateQuestUiState(minPartySize = MAX_PARTY_SIZE, exactPartySize = false)

    val quest = atMax.toQuest(testVenue(id = "venue"), ZoneOffset.UTC)

    // Stepping back below the maximum later finds "At least", as the venue picked
    assertFalse(quest.exactPartySize)
    assertTrue(quest.hasExactPartySize)
  }

  @Test
  fun filledWithAQuestOnAPresetRadiusSelectsThePreset() {
    val form =
        CreateQuestUiState().filledWith(testQuest(), ZoneOffset.UTC, LocalDate.of(2026, 11, 9))

    assertFalse(form.customRadius)
    assertEquals(RadiusPreset.AT_THE_DOOR.meters, form.selectedRadiusPreset)
  }

  @Test
  fun filledWithAQuestKeepsWhereItIs() {
    val today = LocalDate.of(2026, 11, 9)
    val elsewhere = Location(46.5191, 6.5668)
    val placed =
        CreateQuestUiState().filledWith(testQuest(location = elsewhere), ZoneOffset.UTC, today)
    val atVenue = CreateQuestUiState().filledWith(testQuest(), ZoneOffset.UTC, today)

    assertEquals(elsewhere, placed.questLocation)
    assertFalse(placed.atVenue)
    assertNull(atVenue.questLocation)
    assertTrue(atVenue.atVenue)
  }

  // A quest saved under other limits opens, and is saved, within today's
  @Test
  fun filledWithAQuestClampsItsRadiusToTheLimits() {
    val today = LocalDate.of(2026, 11, 9)
    val tooFar = testQuest().copy(radiusMeters = QuestLimits.MAX_RADIUS_METERS + 1)
    val tooClose = testQuest().copy(radiusMeters = QuestLimits.MIN_RADIUS_METERS - 1)

    assertEquals(
        QuestLimits.MAX_RADIUS_METERS,
        CreateQuestUiState().filledWith(tooFar, ZoneOffset.UTC, today).radiusMeters,
    )
    assertEquals(
        QuestLimits.MIN_RADIUS_METERS,
        CreateQuestUiState().filledWith(tooClose, ZoneOffset.UTC, today).radiusMeters,
    )
  }

  @Test
  fun theFirstInvalidFieldFollowsTheFormOrder() {
    val empty = CreateQuestUiState()
    val titled = empty.copy(title = VALID_TITLE)
    val described = titled.copy(description = VALID_DESCRIPTION)
    val complete = described.copy(requirements = VALID_REQUIREMENTS)

    assertEquals(QuestFormField.TITLE, empty.firstInvalidField)
    assertEquals(QuestFormField.DESCRIPTION, titled.firstInvalidField)
    assertEquals(QuestFormField.REQUIREMENTS, described.firstInvalidField)
    assertNull(complete.firstInvalidField)
    assertTrue(complete.canSubmit)
    val longTitle = complete.copy(title = "x".repeat(QuestLimits.TITLE_MAX_LENGTH + 1))
    assertEquals(QuestFormField.TITLE, longTitle.firstInvalidField)
    val blankReward = complete.copy(reward = RewardFormState(type = RewardType.OTHER))
    assertEquals(QuestFormField.REWARD_DESCRIPTION, blankReward.firstInvalidField)
    assertFalse(blankReward.canSubmit)
  }

  @Test
  fun touchingEveryFieldShowsEachBlankError() {
    val touched =
        CreateQuestUiState(reward = RewardFormState(type = RewardType.OTHER)).withAllFieldsTouched()

    assertEquals(QuestTextError.BLANK, touched.titleError)
    assertEquals(QuestTextError.BLANK, touched.descriptionError)
    assertEquals(QuestTextError.BLANK, touched.requirementsError)
    assertEquals(QuestTextError.BLANK, touched.reward.descriptionError)
  }

  @Test
  fun saveIsEnabledOnAnIncompleteFormButNeverSavesIt() {
    val placed = CreateQuestUiState(venueLocation = TEST_LOCATION)

    assertTrue(placed.saveEnabled)
    assertFalse(placed.canSave)
    assertTrue(placed.copy(saveState = SaveState.Failed).saveEnabled)
  }

  @Test
  fun saveIsDisabledUntilTheVenueAndTheQuestAreReadAndWhileSaving() {
    val placed = CreateQuestUiState(venueLocation = TEST_LOCATION)

    assertFalse(CreateQuestUiState().saveEnabled)
    assertFalse(placed.copy(waitingForQuest = true).saveEnabled)
    assertFalse(placed.copy(saveState = SaveState.Saving).saveEnabled)
    assertFalse(placed.copy(saveState = SaveState.Saved("quest-1")).saveEnabled)
  }

  @Test
  fun filledWithAQuestIsNoLongerWaitingForIt() {
    val form =
        CreateQuestUiState(waitingForQuest = true)
            .filledWith(testQuest(), ZoneOffset.UTC, LocalDate.of(2026, 11, 9))
    assertFalse(form.waitingForQuest)
  }
}
