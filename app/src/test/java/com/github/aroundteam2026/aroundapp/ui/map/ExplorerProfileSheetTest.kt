// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.CHAT_DURATION
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.LANDSCAPE_PHONE
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests the sheet that shows an explorer from the map: who they are, and how to start a chat. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB-w413dp-h917dp-mdpi")
class ExplorerProfileSheetTest {
  @get:Rule val compose = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val chats = mutableListOf<String>()
  private var dismissals = 0
  private var offline by mutableStateOf(false)
  private var starting by mutableStateOf(false)
  private var startFailed by mutableStateOf(false)

  /** Shows the sheet for [explorer] until it is dismissed, as the map does. */
  private fun show(explorer: NearbyExplorer = LENA) {
    var open by mutableStateOf(true)
    compose.setContent {
      AroundAppTheme {
        if (open) {
          ExplorerProfileSheet(
              explorer = explorer,
              picture = null,
              offline = offline,
              onStartChat = { chats += it },
              onDismiss = {
                dismissals++
                open = false
              },
              zone = ZoneOffset.UTC,
              starting = starting,
              startFailed = startFailed,
          )
        }
      }
    }
    compose.waitForIdle()
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun startChat() = compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT)

  /** The height of "Start chat", in pixels, whether or not all of it is shown. */
  private fun startChatHeight() = startChat().fetchSemanticsNode().size.height.toFloat()

  /** How much of "Start chat"'s height is inside the sheet, in pixels. */
  private fun startChatShownHeight() = startChat().fetchSemanticsNode().boundsInWindow.height

  @Test
  fun showsTheNameTheWalkingTimeAndWhenTheyAreFreeUntil() {
    show()

    compose.onNodeWithText("Lena M.").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorer_profile_walk_time, 3)).assertIsDisplayed()
    compose
        .onNodeWithText(string(R.string.explorer_profile_free_until, "18:00"))
        .assertIsDisplayed()
  }

  @Test
  fun theWalkingTimeIsRoundedUpAtEightyMetersAMinute() {
    show(LENA.copy(distanceMeters = 241.0))

    compose.onNodeWithText(string(R.string.explorer_profile_walk_time, 4)).assertIsDisplayed()
  }

  @Test
  fun theWalkingTimeIsNeverLessThanOneMinute() {
    show(LENA.copy(distanceMeters = 0.0))

    compose.onNodeWithText(string(R.string.explorer_profile_walk_time, 1)).assertIsDisplayed()
  }

  @Test
  fun withoutADistanceThereIsNoWalkingTime() {
    show(LENA.copy(distanceMeters = null))

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_WALK_TIME).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_FREE_UNTIL).assertIsDisplayed()
  }

  @Test
  fun inviteNamesTheExplorerAndWhenTheyAreFreeUntil() {
    show()

    compose
        .onNodeWithText(
            string(
                R.string.explorer_profile_invite,
                "Lena M.",
                "18:00",
                CHAT_DURATION.inWholeHours,
            )
        )
        .assertIsDisplayed()
  }

  // The map loads the picture; the sheet only shows the one it is given
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theGivenPictureIsShown() {
    val red = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
    compose.setContent {
      AroundAppTheme {
        ExplorerProfileContent(
            LENA,
            red.asImageBitmap(),
            offline = false,
            onStartChat = {},
            onDismiss = {},
            zone = ZoneOffset.UTC,
            starting = false,
            startFailed = false,
        )
      }
    }

    val image = compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_PICTURE).captureToImage()
    val centre = image.toPixelMap()[image.width / 2, image.height / 2].toArgb()
    assertEquals(Color.RED, centre)
  }

  @Test
  fun startChatGivesTheExplorersUid() {
    show()

    startChat().assertIsEnabled().performClick()

    assertEquals(listOf("lena"), chats)
  }

  // The sheet is never taller than the window, so in landscape its edge cuts "Start chat" and the
  // sheet must scroll to show all of it (#916)
  @Test
  @Config(qualifiers = "en-rGB-$LANDSCAPE_PHONE")
  fun inLandscapeTheSheetScrollsToShowAllOfStartChat() {
    show()
    assertTrue(startChatShownHeight() < startChatHeight())

    startChat().performScrollTo()

    assertEquals(startChatHeight(), startChatShownHeight(), 0.5f)
    startChat().performClick()
    assertEquals(listOf("lena"), chats)
  }

  @Test
  fun offlineStartChatIsOffAndSaysItNeedsAConnection() {
    offline = true
    show()

    startChat().assertIsNotEnabled().performClick()

    compose.onNodeWithText(string(R.string.offline_needs_connection)).assertIsDisplayed()
    assertEquals(emptyList<String>(), chats)
  }

  @Test
  fun whileAChatIsBeingStartedStartChatIsOffSoItCannotBeTappedTwice() {
    starting = true
    show()

    startChat().assertIsNotEnabled().performClick()

    assertEquals(emptyList<String>(), chats)
    starting = false
    compose.waitForIdle()
    startChat().assertIsEnabled()
  }

  @Test
  fun aFailedStartSaysSoAboveStartChatWhichStaysOnToTryAgain() {
    startFailed = true
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_FAILED).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.explorer_profile_start_chat_failed)).assertIsDisplayed()
    startChat().assertIsEnabled().performClick()
    assertEquals(listOf("lena"), chats)
  }

  @Test
  fun theFailureIsAnnouncedPolitely() {
    startFailed = true
    show()

    compose
        .onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_FAILED)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  @Test
  fun withoutAFailureThereIsNoErrorLine() {
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_FAILED).assertDoesNotExist()
  }

  @Test
  fun onlineThereIsNoOfflineHint() {
    show()

    compose.onNodeWithText(string(R.string.offline_needs_connection)).assertDoesNotExist()
  }

  @Test
  fun theCloseButtonDismissesTheSheet() {
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_CLOSE).performClick()
    compose.waitForIdle()

    assertEquals(1, dismissals)
  }

  @Test
  fun draggingTheSheetDownDismissesIt() {
    show()

    compose.onNodeWithTag(C.Tag.EXPLORER_PROFILE_SHEET).performTouchInput {
      swipe(Offset(centerX, top + HANDLE_Y), bottomCenter, durationMillis = 300)
    }
    compose.waitForIdle()

    assertEquals(1, dismissals)
  }

  @Test
  fun tappingOutsideTheSheetDismissesIt() {
    show()

    compose
        .onNode(isRoot() and hasAnyDescendant(hasTestTag(C.Tag.EXPLORER_PROFILE_SHEET)))
        .performTouchInput { click(Offset(10f, 10f)) }
    compose.waitForIdle()

    assertEquals(1, dismissals)
  }

  private companion object {
    /** Inside the sheet's handle, so only the sheet's own drag sees the swipe. */
    const val HANDLE_Y = 12f

    /** 18:00 UTC on 30 November 2026. */
    const val UNTIL = 1_796_061_600_000L

    val LENA =
        NearbyExplorer(
            uid = "lena",
            name = "Lena M.",
            pictureUrl = "gs://bucket/lena",
            location = Location(46.5210, 6.6330),
            distanceMeters = 200.0,
            availableUntil = UNTIL,
        )
  }
}
