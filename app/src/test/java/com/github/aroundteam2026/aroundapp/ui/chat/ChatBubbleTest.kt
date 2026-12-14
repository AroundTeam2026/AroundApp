// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.AroundTextStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** A chat message and the avatar beside the other person's messages. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatBubbleTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  private fun showBubble(
      mine: Boolean,
      pending: Boolean = false,
      notSent: Boolean = false,
      text: String = TEXT,
      onPartyCode: ((String) -> Unit)? = {},
  ) {
    compose.setContent {
      AroundAppTheme {
        // A fixed width, so the side the bubble sits on can be measured
        Box(Modifier.width(SCREEN_WIDTH)) {
          ChatBubble(
              text = text,
              time = TIME,
              mine = mine,
              pending = pending,
              avatar = { TestAvatar(name = "Lena M.", picture = null) },
              onPartyCode = onPartyCode,
              notSent = notSent,
          )
        }
      }
    }
  }

  /** The parts of the bubble's text that are links. */
  private fun links(): List<String> {
    val text =
        compose
            .onNodeWithTag(C.Tag.CHAT_BUBBLE)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()
    return text.getLinkAnnotations(0, text.length).map { text.substring(it.start, it.end) }
  }

  @Composable
  private fun TestAvatar(name: String?, picture: ImageBitmap?) =
      ChatAvatar(name, picture, CHAT_BUBBLE_AVATAR_SIZE, AroundTextStyles.Label)

  @Test
  fun theirMessage_showsTheTextTheTimeAndTheirAvatar() {
    showBubble(mine = false)

    compose.onNodeWithTag(C.Tag.CHAT_BUBBLE).assertIsDisplayed()
    compose.onNodeWithText(TEXT).assertIsDisplayed()
    compose.onNodeWithText(TIME).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_AVATAR_INITIALS).assertIsDisplayed()
  }

  @Test
  fun myMessage_hasNoAvatar() {
    showBubble(mine = true)

    compose.onNodeWithText(TEXT).assertIsDisplayed()
    compose.onNodeWithText(TIME).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.CHAT_AVATAR_INITIALS).assertDoesNotExist()
  }

  @Test
  fun myMessage_sitsOnTheRight() {
    showBubble(mine = true)

    val bubble = compose.onNodeWithTag(C.Tag.CHAT_BUBBLE).getUnclippedBoundsInRoot()
    assertTrue(
        "the bubble should be nearer the right edge: $bubble",
        SCREEN_WIDTH - bubble.right < bubble.left,
    )
  }

  @Test
  fun theirMessage_sitsOnTheLeft() {
    showBubble(mine = false)

    val bubble = compose.onNodeWithTag(C.Tag.CHAT_BUBBLE).getUnclippedBoundsInRoot()
    assertTrue(
        "the bubble should be nearer the left edge: $bubble",
        bubble.left < SCREEN_WIDTH - bubble.right,
    )
  }

  @Test
  fun aPendingMessage_saysWaitingToSendInsteadOfTheTime() {
    showBubble(mine = true, pending = true)

    compose.onNodeWithText(context.getString(R.string.waiting_to_send)).assertIsDisplayed()
  }

  @Test
  fun aMessageNotSent_saysSoInsteadOfItsTime() {
    showBubble(mine = true, notSent = true)

    compose.onNodeWithText(context.getString(R.string.chat_not_sent)).assertIsDisplayed()
    compose.onNodeWithText(context.getString(R.string.waiting_to_send)).assertDoesNotExist()
    compose.onNodeWithText(TIME).assertDoesNotExist()
  }

  /** The avatar's colour just inside its top edge, clear of the initials in the middle. */
  private fun avatarColor(color: Color?): Int {
    compose.setContent {
      AroundAppTheme {
        if (color == null) TestAvatar(name = "Lena M.", picture = null)
        else
            ChatAvatar(
                "Lena M.",
                null,
                CHAT_BUBBLE_AVATAR_SIZE,
                AroundTextStyles.Label,
                color = color,
            )
      }
    }
    val bitmap =
        compose.onNodeWithTag(C.Tag.CHAT_AVATAR_INITIALS).captureToImage().asAndroidBitmap()
    return bitmap.getPixel(bitmap.width / 2, 2)
  }

  @Test
  fun avatar_isPurpleUnlessGivenAnotherColour() {
    assertEquals(AroundColors.DarkPurple.toArgb(), avatarColor(null))
    compose.waitForIdle()
  }

  @Test
  fun avatar_takesTheColourItIsGiven() {
    assertEquals(AroundColors.Secondary.toArgb(), avatarColor(AroundColors.Secondary))
  }

  @Test
  fun aPartyCode_isALinkAndTheRestOfTheTextIsNot() {
    showBubble(mine = false, text = "Join us: 7KQ M42, or ABC234 at Café Lumen")

    assertEquals(listOf("7KQ M42", "ABC234"), links())
  }

  /** The reservation chat gives no onPartyCode: its members are already in the party. */
  @Test
  fun aPartyCode_isNoLinkWithoutOnPartyCode() {
    showBubble(mine = false, text = "Join us: 7KQ M42", onPartyCode = null)

    assertEquals(emptyList<String>(), links())
  }

  @Test
  fun aMessageWithoutAPartyCode_hasNoLink() {
    showBubble(mine = true)

    assertEquals(emptyList<String>(), links())
  }

  @Test
  fun avatar_showsTheInitialsWithoutAPicture() {
    compose.setContent { AroundAppTheme { TestAvatar(name = "Lena M.", picture = null) } }

    compose.onNodeWithText("LM", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun avatar_withoutAName_showsAQuestionMark() {
    compose.setContent { AroundAppTheme { TestAvatar(name = null, picture = null) } }

    compose
        .onNodeWithText(
            context.getString(R.string.dashboard_unknown_initials),
            useUnmergedTree = true,
        )
        .assertIsDisplayed()
  }

  @Test
  fun avatar_showsThePictureInsteadOfTheInitials() {
    compose.setContent {
      AroundAppTheme { TestAvatar(name = "Lena M.", picture = ImageBitmap(2, 2)) }
    }

    compose.onNodeWithTag(C.Tag.CHAT_AVATAR_PICTURE).assertIsDisplayed()
    compose.onNodeWithText("LM", useUnmergedTree = true).assertDoesNotExist()
  }

  private companion object {
    const val TEXT = "Hi! I saw you're free until 18:00 too."
    const val TIME = "14:20"
    // Wider than the bubble's widest, so it can't fill the row
    val SCREEN_WIDTH = 400.dp
  }
}
