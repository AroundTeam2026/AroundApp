// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.completion.Completion
import com.github.aroundteam2026.aroundapp.ui.completion.CompletionViewModel
import com.github.aroundteam2026.aroundapp.ui.map.DEFAULT_MAP_CENTER
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The app's own completion screen, run on a [SandboxAppContainer] as a tutorial will. */
@RunWith(AndroidJUnit4::class)
class SandboxScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val quests = listOf(testQuest(proofType = ProofType.TEXT))
  private val world = SandboxWorld(initial = SandboxSnapshot(quests = quests))
  private val container =
      SandboxAppContainer(
          world = world,
          uid = "ada",
          realLocations = FakeLocationRepository(location = null),
          defaultLocation = DEFAULT_MAP_CENTER,
          readPhoto = { byteArrayOf() },
      )

  @Test
  fun whatTheVenueDoesInTheWorldReachesTheScreen() {
    val id = world.book(adasBooking(), "ada").getOrThrow()
    var closes = 0
    compose.setContent {
      WithAppContainer(container) {
        AroundAppTheme {
          Completion(
              venueName = "Café",
              close = { closes++ },
              factory = CompletionViewModel.factory(container, id, "ada"),
          )
        }
      }
    }
    val unavailable = compose.activity.getString(R.string.completion_unavailable)
    compose.onNodeWithText(unavailable).assertIsDisplayed()

    // The form opens once the venue approves the booking
    world.approveBooking(id).getOrThrow()
    compose.waitForIdle()
    compose.onNodeWithText(unavailable).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.COMPLETION_HINT).assertIsDisplayed()

    // And the screen closes once it approves the proof
    world.submitProof(id, "venue", "ada", Proof.Text("A latte")).getOrThrow()
    compose.waitForIdle()
    assertEquals(0, closes)
    world.approveProof(id).getOrThrow()
    compose.waitUntil { closes == 1 }
  }
}
