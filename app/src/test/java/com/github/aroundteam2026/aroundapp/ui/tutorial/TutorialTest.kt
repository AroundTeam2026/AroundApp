// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.ACCEPT_QUEST
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.MAP_TAB
import com.github.aroundteam2026.aroundapp.ui.tutorial.TutorialTarget.NEARBY_QUEST_CARD
import com.github.aroundteam2026.aroundapp.ui.tutorial.flows.ExplorerFirstQuest
import com.github.aroundteam2026.aroundapp.ui.tutorial.flows.VenueFirstQuest
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a flow is written, and the catalog that lists the flows. */
class TutorialTest {
  private val origin = Location(lat = 46.52, lng = 6.57)

  private fun flow(id: String = "flow", role: Role = Role.EXPLORER) =
      tutorial(id, version = 2, role = role) {
        title(android.R.string.ok)
        step(android.R.string.yes) { true }
      }

  @Test
  fun aFlowKeepsWhatItsFileWrites() {
    val flow =
        tutorial("explorer-first-quest", version = 3, role = Role.EXPLORER) {
          title(android.R.string.ok)
          actors { venueApprovesBookings(after = 1.seconds) }
          step(android.R.string.yes, MAP_TAB, perform = tap(MAP_TAB)) {
            NEARBY_QUEST_CARD in visible
          }
          step(
              android.R.string.no,
              ACCEPT_QUEST,
              perform = listOf(tap(ACCEPT_QUEST), type(ACCEPT_QUEST, "Hi")),
          ) {
            world.reservations.isNotEmpty()
          }
          step(android.R.string.cancel, perform = tap(MAP_TAB)) { false }
        }

    assertEquals("explorer-first-quest", flow.id)
    assertEquals(3, flow.version)
    assertEquals(Role.EXPLORER, flow.role)
    assertEquals(android.R.string.ok, flow.title)
    assertEquals(1, flow.actors.size)
    assertEquals(
        listOf(android.R.string.yes, android.R.string.no, android.R.string.cancel),
        flow.steps.map { it.instruction },
    )
    assertEquals(listOf(MAP_TAB, ACCEPT_QUEST, null), flow.steps.map { it.target })
    assertEquals(
        listOf(
            listOf(TutorialAction.Tap(MAP_TAB)),
            listOf(TutorialAction.Tap(ACCEPT_QUEST), TutorialAction.Type(ACCEPT_QUEST, "Hi")),
            listOf(TutorialAction.Tap(MAP_TAB)),
        ),
        flow.steps.map { it.perform },
    )
    val mapOpen = TutorialState(SandboxSnapshot(), visible = setOf(NEARBY_QUEST_CARD))
    assertTrue(flow.steps[0].isDone(mapOpen))
    assertFalse(flow.steps[1].isDone(mapOpen))
  }

  @Test
  fun aFlowStartsFromAnEmptyWorldUnlessItHasAScenario() {
    assertEquals(SandboxSnapshot(), flow().scenario.build(origin, "ada") { "" })

    val withScenario =
        tutorial("venue-first-quest", version = 1, role = Role.VENUE) {
          title(android.R.string.ok)
          scenario { origin, player, string ->
            SandboxSnapshot(
                users = listOf(User(player, string(7), Role.VENUE, origin.lat.toLong()))
            )
          }
          step(android.R.string.yes) { true }
        }

    val user = withScenario.scenario.build(origin, "ada") { "text $it" }.users.single()
    assertEquals("ada", user.uid)
    assertEquals("text 7", user.displayName)
    assertEquals(46L, user.createdAt)
  }

  @Test
  fun aFlowNeedsATitle() {
    assertThrows(IllegalArgumentException::class.java) {
      tutorial("flow", version = 1, role = Role.EXPLORER) { step(android.R.string.yes) { true } }
    }
  }

  @Test
  fun aFlowNeedsAStep() {
    assertThrows(IllegalArgumentException::class.java) {
      tutorial("flow", version = 1, role = Role.EXPLORER) { title(android.R.string.ok) }
    }
  }

  @Test
  fun theCatalogListsARolesFlowsInOrder() {
    val first = flow("first")
    val venue = flow("venue", Role.VENUE)
    val second = flow("second")

    val catalog = TutorialCatalog(listOf(first, venue, second))

    assertEquals(listOf(first, second), catalog.forRole(Role.EXPLORER))
    assertEquals(listOf(venue), catalog.forRole(Role.VENUE))
  }

  @Test
  fun theCatalogRefusesTwoFlowsWithOneId() {
    assertThrows(IllegalArgumentException::class.java) {
      TutorialCatalog(listOf(flow("same"), flow("same", Role.VENUE)))
    }
  }

  @Test
  fun theAppShipsTheFirstQuestOfEachRole() {
    assertEquals(listOf(ExplorerFirstQuest), TutorialCatalog.App.forRole(Role.EXPLORER))
    assertEquals(listOf(VenueFirstQuest), TutorialCatalog.App.forRole(Role.VENUE))
  }
}
