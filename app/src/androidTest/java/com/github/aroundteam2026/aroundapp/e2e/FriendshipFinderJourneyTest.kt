// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.chat.directChatId
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.presence.roundedForPresence
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.ui.visibility.VisibilityPreset
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.kaspersky.kaspresso.testcases.api.testcase.TestCase
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The name of the explorer already visible near the device. */
private const val LENA = "Lena"

/** What the new explorer writes to Lena. */
private const val MESSAGE = "Hi Lena, shall we pick a quest together?"

/** How long Lena stays visible: well past the whole journey. */
private val LENA_VISIBLE_FOR = 2.hours

// The collections and fields the server reads below go through, as `docs/firestore-schema.md`
// names them. The repositories keep theirs private, and these reads must skip their cache anyway.
private const val EXPLORER_PRESENCE = "explorer_presence"
private const val DIRECT_CHATS = "direct_chats"
private const val DIRECT_MESSAGES = "direct_messages"
private const val MEMBER_UIDS = "memberUids"
private const val CLOSES_AT = "closesAt"
private const val SENDER_UID = "senderUid"
private const val TEXT = "text"

/**
 * The Friendship Finder, through the app as it ships on the Auth and Firestore emulators. Lena, an
 * explorer, is already visible near the device. A new explorer shows themself for an hour from the
 * "Meet explorers" card on their Profile, finds Lena among the map's nearby explorers, starts a
 * chat with her from her profile sheet and sends her a message, which the map's chat button counts
 * and "My chats" previews. Signing out hides them. Lena then signs in on the same device: the
 * server no longer has the new explorer's presence and lets her read their chat, the new explorer
 * is no longer around her, and their message waits for her in "My chats".
 */
@RunWith(AndroidJUnit4::class)
class FriendshipFinderJourneyTest : TestCase() {
  @get:Rule val e2e = E2eRule()
  private val composeTestRule = e2e.composeTestRule
  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  private val lenaEmail = "lena-${UUID.randomUUID()}@around.test"

  /** Lena's uid, which the seeding assigns. */
  private lateinit var lenaUid: String
  /** The new explorer's uid, once they registered. */
  private lateinit var explorerUid: String

  /** The chat between the two: each pair of explorers has one, under their sorted uids. */
  private val chatId
    get() = directChatId(explorerUid, lenaUid)

  /**
   * Puts the device at [HERE] and shows Lena there: the nearby explorers are those within 5 km of
   * the explorer, so the app must find the explorer where the test put Lena, whatever fix the
   * emulator has.
   */
  @Before
  fun seedLena(): Unit = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) {
      mockDeviceLocation(HERE)
      val until = System.currentTimeMillis() + LENA_VISIBLE_FOR.inWholeMilliseconds
      lenaUid = seedVisibleExplorer(seedApp(), lenaEmail, LENA, HERE, until)
    }
  }

  @After fun stopMockingLocation() = runBlocking { stopMockingDeviceLocation() }

  @Test
  fun anExplorerShowsThemselfAndChatsWithANearbyExplorerWhoReadsItLater() = run {
    step("Register a new explorer") {
      composeTestRule.createAccount()
      explorerUid = Firebase.auth.currentUser!!.uid
    }
    step("Show themself for an hour from the Meet explorers card") { showForAnHour() }
    step("The server keeps their presence, at the rounded position") {
      val presence = runBlocking {
        withTimeout(SETUP_TIMEOUT_MS) {
          PresenceRepositoryFirestore(Firebase.firestore)
              .observeOwn(explorerUid)
              .filterNotNull()
              .first()
        }
      }
      assertEquals(HERE.roundedForPresence(), presence.location)
      assertTrue(presence.availableUntil > System.currentTimeMillis())
    }
    step("Find Lena among the map's nearby explorers and open her profile") { openLenasProfile() }
    step("Start a chat with her") {
      composeTestRule
          .onNodeWithTag(C.Tag.EXPLORER_PROFILE_START_CHAT)
          .assertIsEnabled()
          .performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.CHAT_SCREEN))
    }
    step("Send her a message, which the chat shows") { sendTheMessage() }
    step("The server keeps the message, from the explorer") {
      val messages = runBlocking {
        withTimeout(SETUP_TIMEOUT_MS) {
          // A write the rules refuse is rolled back, so it never shows up below and the test
          // times out
          Firebase.firestore.waitForPendingWrites().await()
          DirectChatRepositoryFirestore(Firebase.firestore).observeMessages(chatId).first {
            it.isNotEmpty()
          }
        }
      }
      val sent = messages.single()
      assertEquals(explorerUid, sent.senderUid)
      assertEquals(MESSAGE, sent.text)
    }
    step("Back on the map, the chat button counts the open chat and opens My chats") {
      composeTestRule.onNodeWithTag(C.Tag.CHAT_BACK).performClick()
      val oneOpen = context.resources.getQuantityString(R.plurals.my_chats_button_description, 1, 1)
      composeTestRule.waitFor(hasTestTag(C.Tag.MAP_CHATS_BUTTON) and hasContentDescription(oneOpen))
      composeTestRule.onNodeWithTag(C.Tag.MAP_CHATS_BUTTON).performClick()
      seeTheMessageInMyChats()
    }
    step("The explorer signs out, which hides them") {
      composeTestRule.onNodeWithTag(C.Tag.MY_CHATS_BACK).performClick()
      composeTestRule.signOut()
    }
    step("Lena signs in") {
      composeTestRule.signIn(lenaEmail, landsOn = C.Tag.NAV_BAR)
      // The reads below run as whoever the app signed in, so it must be her
      assertEquals(lenaUid, Firebase.auth.currentUser?.uid)
    }
    step("The server no longer has the explorer's presence") { assertThePresenceIsGone() }
    step("Nobody else is around her any more") {
      whileReportingLocation(HERE) {
        composeTestRule.onNodeWithTag(C.Tag.MAP_TAB).performClick()
        composeTestRule.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).performClick()
        // Only once the explorers loaded, none of them: Lena never lists herself
        composeTestRule.waitFor(hasTestTag(C.Tag.EXPLORERS_EMPTY))
      }
    }
    step("The server lets her read the chat and the explorer's message") {
      assertLenaReadsTheMessageFromTheServer()
    }
    step("Her My chats has the chat, which shows the explorer's message") {
      composeTestRule.onNodeWithTag(C.Tag.MAP_CHATS_BUTTON).performClick()
      seeTheMessageInMyChats()
      composeTestRule.onNodeWithTag("${C.Tag.MY_CHATS_ROW}_$chatId").performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.CHAT_SCREEN))
      composeTestRule.waitFor(hasTestTag(C.Tag.CHAT_BUBBLE) and hasText(MESSAGE))
    }
  }

  /**
   * Opens the Profile tab and taps the card's one hour, then waits for the card to offer to hide
   * them, as it does once they are visible.
   */
  private fun showForAnHour() {
    composeTestRule.onNodeWithTag(C.Tag.PROFILE_TAB).performClick()
    val oneHour = C.Tag.VISIBILITY_PRESET_PREFIX + VisibilityPreset.ONE_HOUR.name
    // The presets show once the card has read that the explorer is hidden
    composeTestRule.waitFor(hasTestTag(oneHour))
    // Showing asks for a fresh precise fix, which only a position reported after it answers
    whileReportingLocation(HERE) {
      composeTestRule.onNodeWithTag(oneHour).performScrollTo().assertIsEnabled().performClick()
      composeTestRule.waitFor(hasTestTag(C.Tag.VISIBILITY_HIDE))
    }
  }

  /**
   * Switches the map to its explorers, opens the "Nearby explorers" sheet and taps Lena's card,
   * then waits for her profile sheet.
   */
  private fun openLenasProfile() {
    val lenasCard = hasTestTag(C.Tag.EXPLORER_CARD) and hasText(LENA)
    whileReportingLocation(HERE) {
      composeTestRule.onNodeWithTag(C.Tag.MAP_TAB).performClick()
      composeTestRule.onNodeWithTag(C.Tag.MAP_MODE_EXPLORERS).performClick()
      composeTestRule.onNodeWithTag(C.Tag.EXPLORERS_BUTTON).performClick()
      // The card is merged with its name, so it is looked for in the merged tree
      composeTestRule.waitUntil(TIMEOUT_MS) {
        composeTestRule.onAllNodes(lenasCard).fetchSemanticsNodes().isNotEmpty()
      }
    }
    composeTestRule.onNode(lenasCard).performClick()
    composeTestRule.waitFor(hasTestTag(C.Tag.EXPLORER_PROFILE_SHEET))
  }

  /** Types [MESSAGE], sends it and waits for its bubble. */
  private fun sendTheMessage() {
    composeTestRule.onNodeWithTag(C.Tag.CHAT_INPUT).performTextInput(MESSAGE)
    composeTestRule.closeKeyboard()
    composeTestRule.onNodeWithTag(C.Tag.CHAT_SEND).assertIsEnabled().performClick()
    composeTestRule.waitFor(hasTestTag(C.Tag.CHAT_BUBBLE) and hasText(MESSAGE))
  }

  /**
   * Looks the explorer's presence up on the server, as Lena: the explorers near her come from the
   * same collection, so the map's empty list can't hide a presence that is still there. A query, as
   * the rules refuse her a `get` of a document that doesn't exist.
   */
  private fun assertThePresenceIsGone() {
    val left = runBlocking {
      withTimeout(SETUP_TIMEOUT_MS) {
        Firebase.firestore
            .collection(EXPLORER_PRESENCE)
            .whereEqualTo(FieldPath.documentId(), explorerUid)
            .get(Source.SERVER)
            .await()
      }
    }
    assertTrue("The explorer is still visible after signing out", left.isEmpty)
  }

  /**
   * Reads the chat and its messages from the server, skipping the cache, which still holds what the
   * explorer wrote on this device: only the server's answer shows that the rules let Lena, as a
   * member, read them. The messages are queried by the chat's `closesAt`, as the app queries them.
   */
  private fun assertLenaReadsTheMessageFromTheServer() {
    val chat = runBlocking {
      withTimeout(SETUP_TIMEOUT_MS) {
        Firebase.firestore.collection(DIRECT_CHATS).document(chatId).get(Source.SERVER).await()
      }
    }
    assertTrue("The chat isn't on the server", chat.exists())
    assertEquals(listOf(explorerUid, lenaUid).sorted(), chat.get(MEMBER_UIDS))
    val closesAt = chat.getTimestamp(CLOSES_AT)
    assertNotNull(closesAt)
    assertTrue(closesAt!! > Timestamp.now())
    val messages = runBlocking {
      withTimeout(SETUP_TIMEOUT_MS) {
        chat.reference
            .collection(DIRECT_MESSAGES)
            .whereEqualTo(CLOSES_AT, closesAt)
            .get(Source.SERVER)
            .await()
      }
    }
    val message = messages.documents.single()
    assertEquals(explorerUid, message.getString(SENDER_UID))
    assertEquals(MESSAGE, message.getString(TEXT))
  }

  /** Waits for "My chats" to list the chat, previewing [MESSAGE]. */
  private fun seeTheMessageInMyChats() {
    val inItsRow = hasAnyAncestor(hasTestTag("${C.Tag.MY_CHATS_ROW}_$chatId"))
    composeTestRule.waitFor(hasTestTag(C.Tag.MY_CHATS_SCREEN))
    composeTestRule.waitFor(hasTestTag(C.Tag.MY_CHATS_PREVIEW) and hasText(MESSAGE) and inItsRow)
  }
}
