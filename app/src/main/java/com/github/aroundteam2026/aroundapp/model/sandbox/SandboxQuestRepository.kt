// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import kotlinx.coroutines.flow.Flow

/**
 * [QuestRepository] of a tutorial, on the quests of [world]. Its writes are confirmed at once, so
 * no quest is ever left with [Quest.pendingWrite] set.
 */
class SandboxQuestRepository(private val world: SandboxWorld) : QuestRepository {
  override fun observeActiveQuests(): Flow<List<Quest>> = observeWhere {
    it.status == QuestStatus.ACTIVE
  }

  override fun observeQuestsByVenue(venueId: String): Flow<List<Quest>> = observeWhere {
    it.venueId == venueId
  }

  override fun observeActiveQuestsByVenue(venueId: String): Flow<List<Quest>> = observeWhere {
    it.venueId == venueId && it.status == QuestStatus.ACTIVE
  }

  override fun observeQuest(questId: String): Flow<Quest?> = world.observe { it.quest(questId) }

  override fun observeQuests(questIds: Set<String>): Flow<List<Quest>> = observeWhere {
    it.id in questIds
  }

  override suspend fun getQuest(questId: String): Quest? = world.state.value.quest(questId)

  override suspend fun createQuest(quest: Quest): Result<String> {
    val time = world.now()
    val stored =
        quest.copy(id = world.newId(), createdAt = time, updatedAt = time, pendingWrite = false)
    return world.write { it.copy(quests = it.quests + stored) }.map { stored.id }
  }

  /** An unknown id stores nothing and is still a success, as the real backend refuses it later. */
  override suspend fun updateQuest(quest: Quest): Result<Unit> {
    val time = world.now()
    return world.write {
      it.copy(
          quests =
              it.quests.replace({ stored -> stored.id == quest.id }) { stored ->
                quest.copy(
                    venueId = stored.venueId,
                    createdAt = stored.createdAt,
                    updatedAt = time,
                    pendingWrite = false,
                )
              }
      )
    }
  }

  private fun observeWhere(matches: (Quest) -> Boolean): Flow<List<Quest>> = world.observe {
    it.quests.filter(matches)
  }

  private fun SandboxSnapshot.quest(id: String) = quests.find { it.id == id }
}
