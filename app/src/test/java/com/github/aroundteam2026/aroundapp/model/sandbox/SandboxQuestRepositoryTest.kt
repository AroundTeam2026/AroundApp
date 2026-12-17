// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.testQuest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SandboxQuestRepositoryTest {
  private var time = 5_000L
  private val active = testQuest(id = "active", venueId = "cafe")
  private val draft = testQuest(id = "draft", venueId = "cafe", status = QuestStatus.DRAFT)
  private val other = testQuest(id = "other", venueId = "bar")
  private val world =
      SandboxWorld(
          now = { time },
          initial = SandboxSnapshot(quests = listOf(active, draft, other)),
      )
  private val quests = SandboxQuestRepository(world)

  @Test
  fun explorersSeeActiveQuestsAndAVenueAllOfItsOwn() = runTest {
    val archived = testQuest(id = "archived", venueId = "cafe", status = QuestStatus.ARCHIVED)
    world.write { it.copy(quests = it.quests + archived) }

    assertEquals(listOf(active, other), emissionsOf(quests.observeActiveQuests()).single())
    assertEquals(listOf(active), emissionsOf(quests.observeActiveQuestsByVenue("cafe")).single())
    assertEquals(
        listOf(active, draft, archived),
        emissionsOf(quests.observeQuestsByVenue("cafe")).single(),
    )
  }

  @Test
  fun aNewQuestGetsItsOwnIdAndTheClocksTimeAndIsConfirmed() = runTest {
    val seen = emissionsOf(quests.observeActiveQuestsByVenue("cafe"))
    val written = active.copy(id = "ignored", title = "New", createdAt = 1L, pendingWrite = true)

    val id = quests.createQuest(written).getOrThrow()
    val second = quests.createQuest(written).getOrThrow()

    val stored = written.copy(id = id, createdAt = 5_000L, updatedAt = 5_000L, pendingWrite = false)
    assertEquals(stored, quests.getQuest(id))
    assertNotEquals(id, second)
    assertEquals(
        listOf(listOf(active), listOf(active, stored), listOf(active, stored, stored.copy(second))),
        seen,
    )
  }

  @Test
  fun anUpdateKeepsTheVenueAndCreationTimeAndReachesEveryList() = runTest {
    val one = emissionsOf(quests.observeQuest("draft"))
    val shown = emissionsOf(quests.observeActiveQuests())
    val edited =
        draft.copy(title = "Edited", status = QuestStatus.ACTIVE, location = Location(46.0, 6.0))
    time = 9_000L

    quests
        .updateQuest(edited.copy(venueId = "bar", createdAt = 1L, pendingWrite = true))
        .getOrThrow()

    val stored = edited.copy(updatedAt = 9_000L)
    assertEquals(listOf(draft, stored), one)
    assertEquals(listOf(listOf(active, other), listOf(active, stored, other)), shown)
    assertEquals(other, quests.getQuest("other"))
  }

  // As the real backend, which only refuses the write later
  @Test
  fun updatingAMissingQuestSucceedsButStoresNothing() = runTest {
    assertEquals(Result.success(Unit), quests.updateQuest(active.copy(id = "missing")))

    assertNull(quests.getQuest("missing"))
    assertEquals(listOf(active, draft, other), world.state.value.quests)
  }

  @Test
  fun observingQuestsGivesTheExistingOnesAmongTheIdsAndTheirChanges() = runTest {
    val seen = emissionsOf(quests.observeQuests(setOf("active", "missing")))
    val none = emissionsOf(quests.observeQuests(emptySet()))

    quests.updateQuest(other.copy(title = "Not watched"))
    quests.updateQuest(active.copy(title = "Edited"))

    val edited = active.copy(title = "Edited", updatedAt = 5_000L)
    assertEquals(listOf(listOf(active), listOf(edited)), seen)
    assertEquals(listOf(emptyList<Any>()), none)
  }
}
