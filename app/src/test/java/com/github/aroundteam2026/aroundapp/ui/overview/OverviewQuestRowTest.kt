// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.proof.ProofSender
import com.github.aroundteam2026.aroundapp.ui.quest.CancelStatus
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w413dp-h917dp-mdpi")
class OverviewQuestRowTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()

  @get:Rule val compose = createComposeRule()

  private var clicks = 0

  private fun show(row: OverviewRow) {
    compose.setContent {
      AroundAppTheme { OverviewQuestRow(row, onClick = { clicks++ }, clock = CLOCK) }
    }
  }

  /** The card is one clickable, so its parts are only found in the unmerged tree. */
  private fun part(tag: String) =
      compose.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag("${C.Tag.OVERVIEW_ROW}_$RESERVATION_ID")),
          useUnmergedTree = true,
      )

  /** The text of the card's status, if it says [text]. */
  private fun status(text: String) =
      compose.onNode(
          hasText(text) and hasAnyAncestor(hasTestTag(C.Tag.OVERVIEW_ROW_STATUS)),
          useUnmergedTree = true,
      )

  @Test
  fun aWaitingCardShowsItsQuestVenueSlotAndParty() {
    ShadowSettings.set24HourTimeFormat(true)
    show(row())

    part(C.Tag.OVERVIEW_ROW_TITLE).assertTextEquals("Find the hidden fox")
    part(C.Tag.OVERVIEW_ROW_VENUE).assertTextEquals("Café Lumen · Rue du Pont 1")
    part(C.Tag.QUEST_CHIP_REWARD).assertTextEquals("Free Coffee")
    part(C.Tag.OVERVIEW_ROW_SLOT).assertTextEquals("Today · 08:00")
    part(C.Tag.OVERVIEW_ROW_PARTY).assertTextEquals("1 person")
    status("WAITING FOR THE VENUE").assertIsDisplayed()
    status("APPROVED").assertDoesNotExist()
  }

  @Test
  fun anApprovedCardSaysApproved() {
    show(row(status = OverviewRowStatus.APPROVED, partySize = 3))

    status("APPROVED").assertIsDisplayed()
    status("WAITING FOR THE VENUE").assertDoesNotExist()
    part(C.Tag.OVERVIEW_ROW_PARTY).assertTextEquals("3 people")
  }

  // The Figma frames "Quests tab · proof sent and rejected" and "Quests tab · completed"
  @Test
  fun eachProofStatusSaysWhereTheProofStands() {
    var current by mutableStateOf(OverviewRowStatus.PROOF_SENT)
    compose.setContent {
      AroundAppTheme { OverviewQuestRow(row(status = current), onClick = {}, clock = CLOCK) }
    }

    mapOf(
            OverviewRowStatus.PROOF_SENT to "PROOF SENT",
            OverviewRowStatus.COMPLETED to "COMPLETED",
            OverviewRowStatus.PROOF_REJECTED to "PROOF REJECTED",
        )
        .forEach { (shown, text) ->
          current = shown
          status(text).assertIsDisplayed()
          status("APPROVED").assertDoesNotExist()
        }
  }

  // The Figma frame "Explorer quests · waiting to send"
  @Test
  fun aReservationNotSentYetSaysItIsWaitingToSend() {
    show(row(status = OverviewRowStatus.SENDING))

    status(app.getString(R.string.waiting_to_send).uppercase()).assertIsDisplayed()
    status(app.getString(R.string.overview_status_waiting).uppercase()).assertDoesNotExist()
  }

  // #414, the Figma frame "Quests tab · offline, proof waiting to upload"
  @Test
  fun aQueuedProofSaysItIsWaitingToUpload() {
    show(row(status = OverviewRowStatus.UPLOAD_WAITING))

    status(app.getString(R.string.overview_status_upload_waiting).uppercase()).assertIsDisplayed()
    status("APPROVED").assertDoesNotExist()
  }

  // #624: a proof that failed on the way can be tried again or replaced
  @Test
  fun aProofNotSentOffersToTryAgain() {
    var retries = 0
    var retry by mutableStateOf(ProofRetryStatus.NONE)
    compose.setContent {
      AroundAppTheme {
        OverviewQuestRow(
            row(status = OverviewRowStatus.PROOF_NOT_SENT),
            onClick = {},
            clock = CLOCK,
            onSendNewProof = {},
            proofRetry = retry,
            onRetryProof = { retries++ },
        )
      }
    }

    status(app.getString(R.string.overview_status_proof_not_sent).uppercase()).assertIsDisplayed()
    part(C.Tag.OVERVIEW_SEND_NEW_PROOF).assertIsDisplayed()
    part(C.Tag.OVERVIEW_RETRY_PROOF)
        .assert(hasAnyDescendant(hasText(app.getString(R.string.try_again))))
        .performClick()
    assertEquals(1, retries)
    part(C.Tag.OVERVIEW_RETRY_PROOF_FAILED).assertDoesNotExist()

    retry = ProofRetryStatus.RETRYING
    part(C.Tag.OVERVIEW_RETRY_PROOF)
        .assert(hasAnyDescendant(hasText(app.getString(R.string.overview_retrying_proof))))
        .assertIsNotEnabled()

    retry = ProofRetryStatus.FAILED
    part(C.Tag.OVERVIEW_RETRY_PROOF).assertIsEnabled()
    part(C.Tag.OVERVIEW_RETRY_PROOF_FAILED).assertIsDisplayed()
  }

  @Test
  fun withoutARetryOnlyANewProofIsOffered() {
    compose.setContent {
      AroundAppTheme {
        OverviewQuestRow(
            row(status = OverviewRowStatus.PROOF_NOT_SENT),
            onClick = {},
            clock = CLOCK,
            onSendNewProof = {},
        )
      }
    }

    part(C.Tag.OVERVIEW_SEND_NEW_PROOF).assertIsDisplayed()
    part(C.Tag.OVERVIEW_RETRY_PROOF).assertDoesNotExist()
  }

  // The Figma frame "Quests tab · Send new proof": "Proof sent by Lea"; unnamed, it stays "Proof
  // sent"
  @Test
  fun aProofAnotherMemberSentNamesThem() {
    var sender by mutableStateOf<ProofSender?>(ProofSender("Lea"))
    compose.setContent {
      AroundAppTheme {
        OverviewQuestRow(
            row(status = OverviewRowStatus.PROOF_SENT).copy(proofSender = sender),
            onClick = {},
            clock = CLOCK,
        )
      }
    }
    status(app.getString(R.string.overview_status_proof_sent_by, "Lea").uppercase())
        .assertIsDisplayed()

    sender = ProofSender(null)
    status(app.getString(R.string.overview_status_proof_sent).uppercase()).assertIsDisplayed()
  }

  @Test
  fun aSlotOnAnotherDayShowsItsWeekdayAndDate() {
    val later = SLOT + 2 * DAY
    ShadowSettings.set24HourTimeFormat(true)
    show(row(slotStart = later))

    part(C.Tag.OVERVIEW_ROW_SLOT).assertTextEquals("Sun, Jan 17 · 08:00")
  }

  // The day and time follow the phone's language, here German on the 24-hour clock
  @Test
  @Config(qualifiers = "de")
  fun inGermanTheSlotShowsTheGermanDay() {
    ShadowSettings.set24HourTimeFormat(true)
    show(row(slotStart = SLOT + 2 * DAY))

    part(C.Tag.OVERVIEW_ROW_SLOT)
        .assert(hasText("17. Jan", substring = true) and hasText("08:00", substring = true))
  }

  // The app passes no clock, so the card reads the device's: a quest booked now is today. Skipped
  // on the rare run where midnight passes while the card is drawn, as then "now" is yesterday.
  @Test
  fun withoutAClockTheCardUsesTheDevicesDay() {
    val dayBefore = LocalDate.now()
    compose.setContent {
      AroundAppTheme {
        OverviewQuestRow(row(slotStart = System.currentTimeMillis()), onClick = { clicks++ })
      }
    }
    compose.waitForIdle()
    assumeTrue(LocalDate.now() == dayBefore)

    part(C.Tag.OVERVIEW_ROW_SLOT).assert(hasText("Today · ", substring = true))
  }

  @Test
  fun aCardWithoutAddressOrRewardLeavesThemOut() {
    show(row(address = null, reward = null))

    part(C.Tag.OVERVIEW_ROW_VENUE).assertTextEquals("Café Lumen")
    part(C.Tag.QUEST_CHIP_REWARD).assertDoesNotExist()
  }

  @Test
  fun tappingTheCardCallsOnClick() {
    show(row())

    compose.onNodeWithTag("${C.Tag.OVERVIEW_ROW}_$RESERVATION_ID").performClick()

    assertEquals(1, clicks)
  }

  @Test
  fun theCardTellsScreenReadersWhereItGoes() {
    show(row())

    compose
        .onNodeWithTag("${C.Tag.OVERVIEW_ROW}_$RESERVATION_ID")
        .assert(
            SemanticsMatcher("opens Café Lumen") {
              it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open Café Lumen"
            }
        )
  }

  // Android can pick pattern letters java.time can't read: on some Android versions the day period
  // "B" of Traditional Chinese, here the "b" (AM, PM, noon or midnight) that even the test JDK's
  // java.time rejects with "Unknown pattern letter: b". The slot's formats must still read them.
  @Test
  fun aSlotFormatReadsPatternLettersJavaTimeDoesNot() {
    // The premise: if java.time ever learns "b", this test no longer proves anything
    assertThrows(IllegalArgumentException::class.java) { DateTimeFormatter.ofPattern("h:mm b") }
    val time = slotFormat("hmb", Locale.ENGLISH, UTC).format(Date(SLOT))

    // Checked in parts, as the space before AM varies
    assertTrue(time, time.startsWith("8:00") && time.endsWith("AM"))
  }

  // Traditional Chinese on the 12-hour clock puts the day period before the time
  @Test
  @Config(qualifiers = "zh-rTW")
  fun inTraditionalChineseOnThe12HourClockTheSlotShowsItsTime() {
    ShadowSettings.set24HourTimeFormat(false)
    show(row(slotStart = SLOT + 2 * DAY))

    part(C.Tag.OVERVIEW_ROW_SLOT).assert(hasText("8:00", substring = true))
  }

  // The phone's 12-hour setting adds AM or PM; checked in parts, as the space before it varies
  @Test
  fun onThe12HourClockTheSlotSaysAmOrPm() {
    ShadowSettings.set24HourTimeFormat(false)
    show(row())

    part(C.Tag.OVERVIEW_ROW_SLOT)
        .assert(hasText("Today · 8:00", substring = true) and hasText("AM", substring = true))
  }

  @Test
  fun withoutOnCancelTheCardHasNoCancelButton() {
    show(row())

    cancelButton().assertDoesNotExist()
  }

  @Test
  fun cancellingAsksFirstThenCancelsWithoutOpeningTheVenue() {
    showCancellable()

    cancelButton().assert(hasText("Cancel reservation")).performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertIsDisplayed()
    compose
        .onNode(hasText("Café Lumen will see it cancelled", substring = true))
        .assertIsDisplayed()
    assertEquals(0, cancels)

    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    assertEquals(1, cancels)
    assertEquals(0, clicks)
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertDoesNotExist()
  }

  @Test
  fun keepingTheReservationClosesTheDialogWithoutCancelling() {
    showCancellable()
    cancelButton().performClick()

    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_KEEP).performClick()

    assertEquals(0, cancels)
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertDoesNotExist()
  }

  @Test
  fun whileCancellingTheButtonIsDisabledAndSaysSo() {
    showCancellable(CancelStatus.CANCELLING)

    cancelButton().assertIsNotEnabled().assert(hasText("Cancelling…"))
    part(C.Tag.CANCEL_RESERVATION_FAILED).assertDoesNotExist()
  }

  @Test
  fun afterAFailureTheCardSaysSoAndTryAgainCancelsAtOnce() {
    showCancellable(CancelStatus.FAILED)
    part(C.Tag.CANCEL_RESERVATION_FAILED).assertTextEquals("Couldn't cancel this reservation.")

    cancelButton().assert(hasText("Try again")).performClick()

    // The explorer confirmed the cancel that failed, so the retry doesn't ask again
    assertEquals(1, cancels)
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertDoesNotExist()
  }

  // A member who cancelled here would cancel the reservation for the whole party
  @Test
  fun aMemberSeesLeavePartyAndLeavingAsksFirst() {
    showCancellable(row = row().copy(leave = true))

    cancelButton().assert(hasText("Leave party")).performClick()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_DIALOG).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION_CONFIRM).performClick()

    assertEquals(1, cancels)
  }

  private var cancels = 0

  /** Shows the card of [row] with its cancel button, cancelling as [status] says. */
  private fun showCancellable(status: CancelStatus = CancelStatus.NONE, row: OverviewRow = row()) {
    compose.setContent {
      AroundAppTheme {
        OverviewQuestRow(
            row,
            onClick = { clicks++ },
            clock = CLOCK,
            cancelStatus = status,
            onCancel = { cancels++ },
        )
      }
    }
  }

  /** The cancel button is a clickable of its own, so the card's merged node leaves it out. */
  private fun cancelButton() = compose.onNodeWithTag(C.Tag.CANCEL_RESERVATION)

  private fun row(
      status: OverviewRowStatus = OverviewRowStatus.WAITING,
      partySize: Int = 1,
      address: String? = "Rue du Pont 1",
      reward: Reward? = Reward.FreeItem("Coffee", specifics = null),
      slotStart: Long = SLOT,
  ) =
      OverviewRow(
          reservationId = RESERVATION_ID,
          questId = "fox",
          venueId = VENUE_ID,
          questTitle = "Find the hidden fox",
          reward = reward,
          venueName = "Café Lumen",
          address = address,
          avatar = VenueAvatar.Initials("CL"),
          slotStart = slotStart,
          partySize = partySize,
          status = status,
      )

  private companion object {
    /** 15 January 2027, 08:00 UTC. */
    const val SLOT = 1_800_000_000_000L
    const val DAY = 86_400_000L
    val UTC: ZoneOffset = ZoneOffset.UTC
    /** Two hours after [SLOT], the same day. */
    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(SLOT + 2 * 3_600_000L), UTC)
  }
}
