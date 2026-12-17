// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.dashboard

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import com.github.aroundteam2026.aroundapp.ui.theme.assertSameHeight
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
// Draws the pictures of the avatars
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardReservationRowTest {
  @get:Rule val compose = createComposeRule()

  private var approvals = 0
  private var declines = 0
  private var messages = 0

  private fun show(
      reservation: DashboardReservation,
      clock: Clock = CLOCK,
      saving: Boolean = false,
      offline: Boolean = false,
  ) {
    compose.setContent {
      AroundAppTheme {
        DashboardReservationRow(
            reservation,
            onDecline = { declines++ },
            onApprove = { approvals++ },
            onMessageParty = { messages++ },
            saving = saving,
            offline = offline,
            clock = clock,
        )
      }
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  private fun SemanticsNodeInteraction.text() =
      fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

  /** How many nodes are tagged [tag]. */
  private fun count(tag: String) =
      compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

  private fun members(vararg names: String) = names.map { DashboardMember(it) }

  @Test
  fun bothButtonsKeepTheirFigmaHeight() {
    show(pending())

    // Not padded to Material's 48 dp touch target
    listOf(C.Tag.DASHBOARD_ROW_DECLINE, C.Tag.DASHBOARD_ROW_APPROVE).forEach {
      compose.onNodeWithTag(it, useUnmergedTree = true).assertHeightIsEqualTo(ROW_BUTTON_HEIGHT)
    }
  }

  @Test
  fun theCrossOnDeclineIsAsWideAsInFigma() {
    show(pending())

    // ic_close, drawn for a 36 dp button, shrank to a 3 dp cross at the row's 12 dp (#936)
    val width = iconWidth(C.Tag.DASHBOARD_ROW_DECLINE)
    assertTrue(
        "The cross is $width dp wide",
        width in FIGMA_CROSS_WIDTH..FIGMA_CROSS_WIDTH + ANTIALIAS_SLACK,
    )
  }

  @Test
  fun theTickOnApproveIsAsWideAsInFigma() {
    show(pending())

    // ic_check, drawn for a 14 dp round check, shrank to an 8 dp tick at the row's 12 dp (#972)
    val width = iconWidth(C.Tag.DASHBOARD_ROW_APPROVE)
    assertTrue(
        "The tick is $width dp wide",
        width in FIGMA_TICK_WIDTH..FIGMA_TICK_WIDTH + ANTIALIAS_SLACK,
    )
  }

  /**
   * How wide the icon at the start of the button tagged [tag] is drawn, in pixels (dp at mdpi): the
   * first run of columns with a pixel far from the button's colour around its middle, past the
   * pill's own edge.
   */
  private fun iconWidth(tag: String): Int {
    val pixels = node(tag).captureToImage().toPixelMap()
    val background = pixels[pixels.width / 2, 1].luminance()
    val middle = pixels.height / 2
    val inked =
        (0 until pixels.width).map { x ->
          (middle - ICON_BAND..middle + ICON_BAND).any { y ->
            val pixel = pixels[x, y]
            pixel.alpha > OPAQUE && abs(pixel.luminance() - background) > INK_CONTRAST
          }
        }
    // The pill's antialiased edge stands out from a dark button such as Approve: skip it
    val inside = inked.dropWhile { it }
    return inside.drop(inside.indexOf(true)).takeWhile { it }.size
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  fun onANarrowPhoneWithALargeFontTheApproveButtonFitsAndCentresItsWrappedLabel() {
    show(pending())

    // Half the row: with a 2x font "Approve" needs two lines, where a fixed 44 dp (Figma) cut it
    // off
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.DASHBOARD_ROW_APPROVE,
        string(R.string.dashboard_approve),
        minHeight = ROW_BUTTON_HEIGHT,
    )
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  fun onANarrowPhoneWithALargeFontBothButtonsAreAsTallAsEachOther() {
    show(pending())

    // "Approve" wraps here and "Decline" doesn't: the row keeps the pair even
    compose.assertSameHeight(C.Tag.DASHBOARD_ROW_DECLINE, C.Tag.DASHBOARD_ROW_APPROVE)
  }

  @Test
  fun aPendingRowShowsItsQuestPartyAndButtons() {
    show(pending(partySize = 3))

    compose.onNodeWithTag("${C.Tag.DASHBOARD_ROW}_a").assertIsDisplayed()
    assertEquals("Find the hidden fox", node(C.Tag.DASHBOARD_ROW_TITLE).text())
    assertEquals(
        string(R.string.dashboard_requested, TWELVE_MIN_AGO),
        node(C.Tag.DASHBOARD_ROW_REQUESTED).text(),
    )
    assertEquals("Yusuf S.", node(C.Tag.DASHBOARD_ROW_EXPLORER).text())
    node(C.Tag.DASHBOARD_ROW_LEADER).assertExists()
    assertEquals(
        context.resources.getQuantityString(R.plurals.dashboard_party_size, 3, 3),
        node(C.Tag.DASHBOARD_ROW_PARTY).text(),
    )
    node(C.Tag.DASHBOARD_ROW_DECLINE).assertIsDisplayed().assertIsEnabled()
    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsDisplayed().assertIsEnabled()
    node(C.Tag.DASHBOARD_ROW_APPROVED).assertDoesNotExist()
  }

  @Test
  fun aRowWhoseAnswerIsSavingDisablesBothButtons() {
    show(pending(), saving = true)

    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsNotEnabled()
    node(C.Tag.DASHBOARD_ROW_DECLINE).assertIsNotEnabled()
    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()

    assertEquals(0, approvals)
    assertEquals(0, declines)
  }

  @Test
  fun anOfflineRowDisablesBothButtons() {
    show(pending(), offline = true)

    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsNotEnabled()
    node(C.Tag.DASHBOARD_ROW_DECLINE).assertIsNotEnabled()
    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()

    assertEquals(0, approvals)
    assertEquals(0, declines)
  }

  @Test
  fun declineAsksFirstWithTheExplorersName() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()

    compose.onNodeWithText(string(R.string.dashboard_decline_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.dashboard_decline_text, "Yusuf S.")).assertIsDisplayed()
    assertEquals(0, declines)
  }

  @Test
  fun confirmingDeclines() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).performClick()

    assertEquals(1, declines)
    assertEquals(0, approvals)
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).assertDoesNotExist()
  }

  @Test
  fun keepingItDoesNotDecline() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE_KEEP).performClick()

    assertEquals(0, declines)
    node(C.Tag.DASHBOARD_ROW_DECLINE_KEEP).assertDoesNotExist()
  }

  @Test
  fun approveAsksFirstWithTheExplorersName() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()

    compose.onNodeWithText(string(R.string.dashboard_approve_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.dashboard_approve_text, "Yusuf S.")).assertIsDisplayed()
    assertEquals(0, approvals)
  }

  @Test
  fun confirmingApproves() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()
    node(C.Tag.DASHBOARD_ROW_APPROVE_CONFIRM).performClick()

    assertEquals(1, approvals)
    assertEquals(0, declines)
    node(C.Tag.DASHBOARD_ROW_APPROVE_CONFIRM).assertDoesNotExist()
  }

  @Test
  fun notYetDoesNotApprove() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()
    node(C.Tag.DASHBOARD_ROW_APPROVE_KEEP).performClick()

    assertEquals(0, approvals)
    node(C.Tag.DASHBOARD_ROW_APPROVE_KEEP).assertDoesNotExist()
  }

  @Test
  fun anOpenDialogStaysOpenAcrossARecreation() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      AroundAppTheme {
        DashboardReservationRow(pending(), onDecline = { declines++ }, onApprove = {})
      }
    }
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()

    restoration.emulateSavedInstanceStateRestore()

    compose.onNodeWithText(string(R.string.dashboard_decline_title)).assertIsDisplayed()
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).performClick()
    assertEquals(1, declines)
  }

  @Test
  fun goingOfflineClosesAnOpenDialogForGood() {
    val offline = mutableStateOf(false)
    compose.setContent {
      AroundAppTheme {
        DashboardReservationRow(
            pending(),
            onDecline = { declines++ },
            onApprove = {},
            offline = offline.value,
        )
      }
    }
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()

    offline.value = true
    compose.waitForIdle()
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).assertDoesNotExist()

    // Back online, it doesn't come back on its own
    offline.value = false
    compose.waitForIdle()

    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).assertDoesNotExist()
    assertEquals(0, declines)
  }

  @Test
  fun aBlockedApproveClosesItsDialogButNotDeclines() {
    val reservation = mutableStateOf(pending())
    compose.setContent {
      AroundAppTheme {
        DashboardReservationRow(reservation.value, onDecline = {}, onApprove = { approvals++ })
      }
    }
    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()

    reservation.value = pending().copy(approveBlock = ApproveBlock.TooFew(1))
    compose.waitForIdle()

    node(C.Tag.DASHBOARD_ROW_APPROVE_CONFIRM).assertDoesNotExist()
    assertEquals(0, approvals)
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).assertIsDisplayed()
  }

  @Test
  fun anExplorerWhoseProfileCantBeReadIsThisExplorer() {
    show(pending().copy(explorerName = null))

    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()

    compose
        .onNodeWithText(
            string(
                R.string.dashboard_approve_text,
                string(R.string.dashboard_answer_unknown_explorer),
            )
        )
        .assertIsDisplayed()
  }

  @Test
  fun aRowThatCanBeApprovedShowsNoReason() {
    show(pending())

    node(C.Tag.DASHBOARD_ROW_APPROVE_BLOCKED).assertDoesNotExist()
  }

  @Test
  fun aPartyBelowItsSizeDisablesOnlyApproveAndSaysHowManyMore() {
    show(pending().copy(approveBlock = ApproveBlock.TooFew(2)))

    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsNotEnabled()
    node(C.Tag.DASHBOARD_ROW_DECLINE).assertIsEnabled()
    assertEquals(
        context.resources.getQuantityString(R.plurals.dashboard_approve_needs_more, 2, 2),
        node(C.Tag.DASHBOARD_ROW_APPROVE_BLOCKED).text(),
    )
    node(C.Tag.DASHBOARD_ROW_APPROVE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE).performClick()
    node(C.Tag.DASHBOARD_ROW_DECLINE_CONFIRM).performClick()

    assertEquals(0, approvals)
    assertEquals(1, declines)
  }

  @Test
  fun aPartyAboveAnExactSizeSaysTheSize() {
    show(pending(partySize = 3).copy(approveBlock = ApproveBlock.TooMany(joined = 3, size = 2)))

    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsNotEnabled()
    assertEquals(
        context.resources.getQuantityString(R.plurals.dashboard_approve_too_many, 3, 3, 2),
        node(C.Tag.DASHBOARD_ROW_APPROVE_BLOCKED).text(),
    )
  }

  @Test
  fun aDeletedQuestSaysItCantBeApproved() {
    show(pending().copy(questTitle = null, approveBlock = ApproveBlock.QuestMissing))

    node(C.Tag.DASHBOARD_ROW_APPROVE).assertIsNotEnabled()
    assertEquals(
        string(R.string.dashboard_approve_quest_missing),
        node(C.Tag.DASHBOARD_ROW_APPROVE_BLOCKED).text(),
    )
  }

  @Test
  fun aPartyNamesItsOtherMembersAndHowManyJoined() {
    show(
        pending(partySize = 3)
            .copy(
                members = members("Yusuf S.", "Lea M.", "Max K."),
                groupSize = 4,
                exactGroupSize = true,
            )
    )

    assertEquals("with Lea M., Max K. · 3 of 4 joined", node(C.Tag.DASHBOARD_ROW_PARTY).text())
    assertEquals(3, count(C.Tag.DASHBOARD_ROW_INITIALS))
    node(C.Tag.DASHBOARD_ROW_MORE).assertDoesNotExist()
  }

  @Test
  fun aQuestForAtLeastAGroupSaysHowManyJoinedAndItsMinimum() {
    show(
        pending(partySize = 6)
            .copy(
                members = members("Nora B.", "Elif T.", "Sam R.", "Ana P.", "Tom L.", "Ida K."),
                groupSize = 4,
            )
    )

    // Not "6 of 4 joined": more can still join
    assertEquals(
        "with Elif T., Sam R. +3 · 6 joined · at least 4",
        node(C.Tag.DASHBOARD_ROW_PARTY).text(),
    )
  }

  @Test
  fun othersWithoutANameAreStillCounted() {
    show(
        pending()
            .copy(
                members = listOf(DashboardMember("Yusuf S."), DashboardMember(null)),
                groupSize = 4,
                exactGroupSize = true,
            )
    )

    assertEquals("with +1 · 2 of 4 joined", node(C.Tag.DASHBOARD_ROW_PARTY).text())
  }

  @Test
  fun aBigPartyShowsThreeAvatarsAndCountsTheRest() {
    show(
        pending(partySize = 6)
            .copy(members = members("Nora B.", "Elif T.", "Sam R.", "Ana P.", "Tom L.", "Ida K."))
    )

    assertEquals("with Elif T., Sam R. +3 · Party of 6", node(C.Tag.DASHBOARD_ROW_PARTY).text())
    assertEquals(3, count(C.Tag.DASHBOARD_ROW_INITIALS))
    assertEquals("+3", node(C.Tag.DASHBOARD_ROW_MORE).text())
  }

  @Test
  fun membersWithoutANameAreCountedNotNamed() {
    show(
        pending(partySize = 3)
            .copy(
                members =
                    listOf(
                        DashboardMember("Yusuf S."),
                        DashboardMember(null),
                        DashboardMember("Lea M."),
                    )
            )
    )

    assertEquals("with Lea M. +1 · Party of 3", node(C.Tag.DASHBOARD_ROW_PARTY).text())
  }

  @Test
  fun aMemberWithAPictureShowsItInsteadOfInitials() {
    show(
        pending()
            .copy(
                members =
                    listOf(
                        DashboardMember("Yusuf S."),
                        DashboardMember("Lea M.", ImageBitmap(2, 2)),
                    )
            )
    )

    assertEquals(1, count(C.Tag.DASHBOARD_ROW_PICTURE))
    assertEquals(1, count(C.Tag.DASHBOARD_ROW_INITIALS))
  }

  @Test
  fun aLoneExplorerOfAGroupQuestShowsHowManyJoined() {
    show(pending(partySize = 1).copy(members = members("Yusuf S."), groupSize = 4))

    assertEquals("1 joined · at least 4", node(C.Tag.DASHBOARD_ROW_PARTY).text())
    node(C.Tag.DASHBOARD_ROW_LEADER).assertDoesNotExist()
  }

  @Test
  fun anApprovedRowShowsItsPillButNoButtons() {
    show(pending().copy(approved = true))

    node(C.Tag.DASHBOARD_ROW_APPROVED).assertIsDisplayed()
    node(C.Tag.DASHBOARD_ROW_APPROVE).assertDoesNotExist()
    node(C.Tag.DASHBOARD_ROW_DECLINE).assertDoesNotExist()
  }

  @Test
  fun anApprovedRowWithItsChatOpenOffersToMessageTheParty() {
    show(pending().copy(approved = true, chatOpen = true), offline = true)

    // Opening the chat needs no connection: it shows what it has and says it is offline
    compose
        .onNodeWithTag(C.Tag.DASHBOARD_ROW_MESSAGE)
        .assertTextEquals(string(R.string.dashboard_message_party))
        .assertIsEnabled()
        .assertHeightIsEqualTo(MESSAGE_BUTTON_HEIGHT)
        .performClick()

    assertEquals(1, messages)
  }

  @Test
  fun anApprovedRowWhoseChatClosedDoesNotOfferIt() {
    show(pending().copy(approved = true))

    node(C.Tag.DASHBOARD_ROW_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun anApprovedRowAtItsSizeHasNoWarning() {
    show(pending().copy(approved = true, groupSize = GROUP_SIZE))

    node(C.Tag.DASHBOARD_ROW_PARTY_SHORT).assertDoesNotExist()
  }

  @Test
  fun anApprovedPartyBelowItsSizeSaysHowManyToExpect() {
    show(
        pending(partySize = SHORT_PARTY)
            .copy(approved = true, groupSize = GROUP_SIZE, shortOfSize = GROUP_SIZE)
    )

    assertEquals(
        string(R.string.dashboard_party_short, SHORT_PARTY, GROUP_SIZE),
        node(C.Tag.DASHBOARD_ROW_PARTY_SHORT).text(),
    )
  }

  @Test
  fun aSoloVisitHasNoLeaderTag() {
    show(pending(partySize = 1))

    assertEquals(string(R.string.dashboard_party_solo), node(C.Tag.DASHBOARD_ROW_PARTY).text())
    node(C.Tag.DASHBOARD_ROW_LEADER).assertDoesNotExist()
  }

  @Test
  fun anUnknownQuestAndExplorerShowPlaceholders() {
    show(pending().copy(questTitle = null, explorerName = null))

    assertEquals(string(R.string.dashboard_unknown_quest), node(C.Tag.DASHBOARD_ROW_TITLE).text())
    assertEquals(
        string(R.string.dashboard_unknown_explorer),
        node(C.Tag.DASHBOARD_ROW_EXPLORER).text(),
    )
  }

  @Test
  fun aRequestUnderAMinuteOldIsJustNow() {
    show(pending().copy(requestedAt = NOW - JUST_NOW_AGE_MS))

    assertEquals(
        string(R.string.dashboard_requested_just_now),
        node(C.Tag.DASHBOARD_ROW_REQUESTED).text(),
    )
  }

  @Test
  fun theRequestedTimeMovesOnWhileTheRowIsShown() {
    val clock = MovingClock(NOW)
    show(pending().copy(requestedAt = NOW - JUST_NOW_AGE_MS), clock)

    clock.now = NOW + DateUtils.MINUTE_IN_MILLIS
    compose.mainClock.advanceTimeBy(DateUtils.MINUTE_IN_MILLIS)

    assertEquals(
        string(R.string.dashboard_requested, ONE_MIN_AGO),
        node(C.Tag.DASHBOARD_ROW_REQUESTED).text(),
    )
  }

  /** A clock the test moves on by hand, like the phone's while the dashboard stays open. */
  private class MovingClock(var now: Long) : Clock() {
    override fun getZone(): ZoneId = ZONE

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = Instant.ofEpochMilli(now)
  }

  private companion object {
    val ZONE: ZoneId = ZoneId.of("Europe/Zurich")
    val NOW: Long = LocalDateTime.of(2026, 10, 28, 14, 0).atZone(ZONE).toInstant().toEpochMilli()
    val CLOCK: Clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZONE)

    /** Under a minute, so the row says "just now". */
    const val JUST_NOW_AGE_MS = 30_000L
    const val REQUEST_AGE_MS = 12 * DateUtils.MINUTE_IN_MILLIS

    // Android's English relative times, which the row puts after "Requested"
    const val TWELVE_MIN_AGO = "12 min. ago"
    const val ONE_MIN_AGO = "1 min. ago"

    /** A quest's group size, and a party below it. */
    const val GROUP_SIZE = 4
    const val SHORT_PARTY = 3

    /**
     * Figma's cross on "Decline", 9 dp wide plus 0.9 dp of round end on each side for its 1.8 dp
     * stroke.
     */
    const val FIGMA_CROSS_WIDTH = 11
    /**
     * Figma's tick on "Approve", 12 dp wide plus 1 dp of round end on each side for its 2 dp
     * stroke. Squeezed into the 12 dp icon slot, it draws 12 dp wide; ic_check drew 8 dp.
     */
    const val FIGMA_TICK_WIDTH = 14
    /**
     * The pixel an icon may gain from antialiasing. Row icons are no longer scaled down, so the
     * width tests bound them from above too: an icon drawn too large must fail as well.
     */
    const val ANTIALIAS_SLACK = 1
    /** How far above and below the button's middle the icon is looked for: half its 12 dp. */
    const val ICON_BAND = 6
    const val OPAQUE = 0.9f
    /** How far from the button's luminance a pixel of the icon is. */
    const val INK_CONTRAST = 0.3f

    fun pending(partySize: Int = 2) =
        DashboardReservation(
            reservationId = "a",
            questTitle = "Find the hidden fox",
            explorerName = "Yusuf S.",
            partySize = partySize,
            requestedAt = NOW - REQUEST_AGE_MS,
            approved = false,
        )
  }
}
