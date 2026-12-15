// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.quest.create

import com.github.aroundteam2026.aroundapp.model.quest.DiscountUnit
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.ui.quest.create.DiscountAmountError.NOT_A_NUMBER
import com.github.aroundteam2026.aroundapp.ui.quest.create.DiscountAmountError.TOO_LARGE
import com.github.aroundteam2026.aroundapp.ui.quest.create.DiscountAmountError.TOO_MANY_DECIMALS
import com.github.aroundteam2026.aroundapp.ui.quest.create.DiscountAmountError.TOO_SMALL
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardFormStateTest {
  private val freeItem = RewardFormState(type = RewardType.FREE_ITEM, itemName = "Coffee")
  private val discount = RewardFormState(type = RewardType.DISCOUNT, discountAmount = "15")
  private val other = RewardFormState(type = RewardType.OTHER, description = "A tour")

  @Test
  fun noTypeIsAValidFormWithNoReward() {
    val reward = RewardFormState(itemName = "x".repeat(QuestLimits.REWARD_ITEM_MAX_LENGTH + 1))
    assertTrue(reward.isValid)
    assertNull(reward.toReward())
  }

  @Test
  fun freeItemIsTrimmedAndBlankSpecificsAreDropped() {
    assertEquals(
        Reward.FreeItem("Coffee", null),
        freeItem.copy(itemName = " Coffee ", itemSpecifics = "  ").toReward(),
    )
    assertEquals(
        Reward.FreeItem("Coffee", "Any size"),
        freeItem.copy(itemSpecifics = " Any size ").toReward(),
    )
  }

  @Test
  fun aLeadingFreeIsSavedAsTyped() {
    assertEquals(
        Reward.FreeItem(NAME_WITH_FREE, null),
        freeItem.copy(itemName = NAME_WITH_FREE).toReward(),
    )
  }

  @Test
  fun discountKeepsItsUnitAndReadsACommaAsADecimalPoint() {
    assertEquals(Reward.Discount(15.0, DiscountUnit.PERCENT, null), discount.toReward())
    assertEquals(
        Reward.Discount(12.5, DiscountUnit.CHF, "Hot drinks"),
        discount
            .copy(
                discountAmount = " 12,5 ",
                discountUnit = DiscountUnit.CHF,
                discountSpecifics = "Hot drinks ",
            )
            .toReward(),
    )
  }

  @Test
  fun discountAmountIsOnlyDigitsWithAnOptionalDecimalPointOrComma() {
    // toDoubleOrNull() or a person reads most of these as numbers, but none is plain decimal input
    listOf("abc", "Infinity", "NaN", "1e3", "15f", "0x1p4", "+5", "-5", ".", "1 000", "١٥")
        .forEach { amount -> assertAmountError(DiscountUnit.CHF, amount, NOT_A_NUMBER) }
  }

  @Test
  fun discountAmountMayStartOrEndWithItsDecimalPoint() {
    assertEquals(
        Reward.Discount(0.5, DiscountUnit.PERCENT, null),
        discount.copy(discountAmount = ".5").toReward(),
    )
    assertEquals(
        Reward.Discount(5.0, DiscountUnit.PERCENT, null),
        discount.copy(discountAmount = "5,").toReward(),
    )
  }

  @Test
  fun discountAmountHasAtMostTwoDecimals() {
    assertAmountError(DiscountUnit.CHF, "0.015", TOO_MANY_DECIMALS)
    assertAmountError(DiscountUnit.PERCENT, "99,996", TOO_MANY_DECIMALS)
    assertAmountError(DiscountUnit.CHF, "0,99", null)
    // Some phones read these as a thousand or half a franc, so none is taken at face value
    listOf("1,000", "1.000", "0,500").forEach {
      assertAmountError(DiscountUnit.CHF, it, TOO_MANY_DECIMALS)
    }
  }

  @Test
  fun eachTypeKeepsItsOwnSpecifics() {
    val typed = discount.withSpecifics("Hot drinks")
    assertEquals("Hot drinks", typed.specifics)

    val item = typed.copy(type = RewardType.FREE_ITEM, itemName = "Coffee")
    assertEquals("", item.specifics)
    assertEquals(Reward.FreeItem("Coffee", null), item.toReward())

    assertEquals("Hot drinks", item.copy(type = RewardType.DISCOUNT).specifics)
    assertEquals(other, other.withSpecifics("Ignored"))
  }

  @Test
  fun discountAmountIsWithinTheLimitsOfItsUnit() {
    assertAmountError(DiscountUnit.CHF, "0", TOO_SMALL)
    assertAmountError(DiscountUnit.PERCENT, "0.00", TOO_SMALL)
    assertAmountError(DiscountUnit.CHF, "0.01", null)
    assertAmountError(DiscountUnit.PERCENT, "100", null)
    assertAmountError(DiscountUnit.PERCENT, "100.01", TOO_LARGE)
    assertAmountError(DiscountUnit.CHF, "1000", null)
    assertAmountError(DiscountUnit.CHF, "1000.01", TOO_LARGE)
    assertAmountError(DiscountUnit.CHF, "99999999999999999999", TOO_LARGE)
  }

  private fun assertAmountError(unit: DiscountUnit, amount: String, error: DiscountAmountError?) {
    val reward = discount.copy(discountAmount = amount, discountUnit = unit)
    assertEquals("$amount $unit", error, reward.discountAmountError)
    assertEquals("$amount $unit", error == null, reward.isValid)
  }

  @Test
  fun otherIsTrimmed() {
    assertEquals(Reward.Other("A tour"), other.copy(description = " A tour ").toReward())
  }

  @Test
  fun freeItemNeedsANameWithinItsLimit() {
    assertTrue(freeItem.isValid)
    assertFalse(freeItem.copy(itemName = " ").isValid)
    assertFalse(
        freeItem.copy(itemName = "x".repeat(QuestLimits.REWARD_ITEM_MAX_LENGTH + 1)).isValid
    )
  }

  @Test
  fun tooLongSpecificsShowAtOnceAndBlockTheReward() {
    val tooLong = "x".repeat(QuestLimits.REWARD_SPECIFICS_MAX_LENGTH + 1)
    listOf(freeItem.copy(itemSpecifics = tooLong), discount.copy(discountSpecifics = tooLong))
        .forEach { reward ->
          assertEquals(reward.type.toString(), QuestTextError.TOO_LONG, reward.specificsError)
          assertFalse(reward.type.toString(), reward.isValid)
        }
  }

  @Test
  fun otherNeedsADescriptionAndIgnoresTheItemName() {
    assertTrue(other.copy(itemName = "").isValid)
    assertFalse(other.copy(description = "").isValid)
  }

  @Test
  fun blankErrorsWaitUntilTheFieldIsTouched() {
    val untouched = RewardFormState(type = RewardType.FREE_ITEM)
    assertNull(untouched.itemNameError)
    assertNull(untouched.descriptionError)
    assertNull(untouched.discountAmountError)
    assertFalse(untouched.copy(type = RewardType.DISCOUNT).isValid)
    assertEquals(
        DiscountAmountError.BLANK,
        untouched.copy(discountAmountTouched = true).discountAmountError,
    )
    assertEquals(QuestTextError.BLANK, untouched.copy(itemNameTouched = true).itemNameError)
    assertEquals(QuestTextError.BLANK, untouched.copy(descriptionTouched = true).descriptionError)
  }

  @Test
  fun rewardExpiresAtTheMidnightThatEndsItsLastDay() {
    val lastDay = LocalDate.of(2026, 12, 31)
    val endOfDay = LocalDate.of(2027, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    assertEquals(
        Reward.Other("A tour", endOfDay),
        other.copy(expiryDate = lastDay).toReward(ZoneOffset.UTC),
    )
    assertNull(other.toReward(ZoneOffset.UTC)?.expiresAt)
  }

  @Test
  fun anExpiryThatHasPassedBlocksAnyRewardButNotNoReward() {
    assertFalse(other.copy(expiryInPast = true).isValid)
    assertTrue(RewardFormState(expiryInPast = true).isValid)
  }

  @Test
  fun fromRewardFillsEachTypeAndRoundTrips() {
    val rewards =
        listOf(
            Reward.Discount(15.0, DiscountUnit.PERCENT, "Hot drinks"),
            Reward.Discount(2.5, DiscountUnit.CHF, null),
            Reward.FreeItem("Coffee", "Any size"),
            Reward.Other("A tour"),
            null,
        )
    rewards.forEach {
      val form = RewardFormState.fromReward(it, ZoneOffset.UTC, TODAY)
      assertTrue(form.isValid)
      assertEquals(it, form.toReward(ZoneOffset.UTC))
    }
  }

  // "15", not "15.0" or "1.5E1", as the venue would type it
  @Test
  fun fromRewardShowsTheAmountAsTyped() {
    val form =
        RewardFormState.fromReward(
            Reward.Discount(15.0, DiscountUnit.PERCENT, null),
            ZoneOffset.UTC,
            TODAY,
        )
    assertEquals("15", form.discountAmount)
  }

  @Test
  fun fromRewardShowsTheLastDayAndRoundTripsTheExpiry() {
    val lastDay = LocalDate.of(2026, 12, 31)
    val expiresAt = other.copy(expiryDate = lastDay).toReward(ZoneOffset.UTC)!!.expiresAt
    val form = RewardFormState.fromReward(Reward.Other("A tour", expiresAt), ZoneOffset.UTC, TODAY)

    assertEquals(lastDay, form.expiryDate)
    assertFalse(form.expiryInPast)
    assertEquals(expiresAt, form.toReward(ZoneOffset.UTC)?.expiresAt)
  }

  @Test
  fun fromRewardFlagsAnExpiryThatHasPassed() {
    val expiresAt = other.copy(expiryDate = TODAY.minusDays(1)).toReward(ZoneOffset.UTC)!!.expiresAt
    val form = RewardFormState.fromReward(Reward.Other("A tour", expiresAt), ZoneOffset.UTC, TODAY)

    assertTrue(form.expiryInPast)
    assertFalse(form.isValid)
  }

  @Test
  fun theFirstInvalidFieldIsThePickedTypesOwn() {
    assertEquals(
        QuestFormField.REWARD_AMOUNT,
        discount.copy(discountAmount = "").firstInvalidField,
    )
    assertEquals(QuestFormField.REWARD_ITEM, freeItem.copy(itemName = " ").firstInvalidField)
    assertEquals(
        QuestFormField.REWARD_DESCRIPTION,
        other.copy(description = "").firstInvalidField,
    )
    assertNull(discount.firstInvalidField)
    assertNull(freeItem.firstInvalidField)
    assertNull(other.firstInvalidField)
  }

  @Test
  fun specificsThenAPastExpiryComeAfterThePickedTypesField() {
    val longSpecifics = "x".repeat(QuestLimits.REWARD_SPECIFICS_MAX_LENGTH + 1)
    assertEquals(
        QuestFormField.REWARD_SPECIFICS,
        discount.copy(discountSpecifics = longSpecifics, expiryInPast = true).firstInvalidField,
    )
    assertEquals(
        QuestFormField.REWARD_SPECIFICS,
        freeItem.copy(itemSpecifics = longSpecifics).firstInvalidField,
    )
    assertEquals(QuestFormField.REWARD_EXPIRY, other.copy(expiryInPast = true).firstInvalidField)
    assertFalse(other.copy(expiryInPast = true).isValid)
  }

  @Test
  fun noRewardHasNoInvalidFieldEvenWithAPastExpiryLeft() {
    assertNull(RewardFormState(expiryInPast = true).firstInvalidField)
  }

  @Test
  fun touchingEveryFieldShowsTheBlankErrorOfThePickedTypeOnly() {
    val discount = RewardFormState(type = RewardType.DISCOUNT).withAllFieldsTouched()
    val freeItem = RewardFormState(type = RewardType.FREE_ITEM).withAllFieldsTouched()
    val other = RewardFormState(type = RewardType.OTHER).withAllFieldsTouched()

    assertEquals(DiscountAmountError.BLANK, discount.discountAmountError)
    assertEquals(QuestTextError.BLANK, freeItem.itemNameError)
    assertEquals(QuestTextError.BLANK, other.descriptionError)
    // Picking another type afterwards shows no error until the venue types in it
    assertNull(discount.copy(type = RewardType.FREE_ITEM).itemNameError)
    assertNull(freeItem.copy(type = RewardType.OTHER).descriptionError)
    assertNull(other.copy(type = RewardType.DISCOUNT).discountAmountError)
  }

  @Test
  fun touchingEveryFieldWithNoRewardChangesNothing() {
    val none = RewardFormState()

    assertEquals(none, none.withAllFieldsTouched())
  }

  private companion object {
    val TODAY: LocalDate = LocalDate.of(2026, 11, 9)
    const val NAME_WITH_FREE = "Free muffin"
  }
}
