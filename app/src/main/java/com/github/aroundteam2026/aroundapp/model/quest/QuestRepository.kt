// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

import kotlinx.coroutines.flow.Flow

/** Reads and writes [Quest]s. ViewModels depend on this interface only. */
interface QuestRepository {
  /**
   * Observes the quests explorers can see: the current list on collection, then on every change.
   *
   * @return Every [QuestStatus.ACTIVE] quest, in no particular order.
   * @throws Exception From the flow if the backend stops the listener, e.g. permission denied after
   *   sign-out. Collectors must catch it, e.g. with `.catch`, or it crashes their scope.
   */
  fun observeActiveQuests(): Flow<List<Quest>>

  /**
   * Observes all of one venue's quests, drafts included, on collection and on every change, also
   * when the backend confirms a write, which only changes [Quest.pendingWrite]. Only that venue may
   * observe them, since the backend shows a draft to its venue alone.
   *
   * @param venueId The venue's id.
   * @return The quests in no particular order, with [Quest.pendingWrite] set while unconfirmed.
   * @throws Exception From the flow if the backend stops the listener, as in [observeActiveQuests].
   */
  fun observeQuestsByVenue(venueId: String): Flow<List<Quest>>

  /**
   * Observes the quests explorers can see at one venue, on collection and on every change. The
   * backend filters them, so explorers don't download the venue's drafts and archived quests.
   *
   * @param venueId The venue's id.
   * @return The venue's [QuestStatus.ACTIVE] quests, in no particular order.
   * @throws Exception From the flow if the backend stops the listener, as in [observeActiveQuests].
   */
  fun observeActiveQuestsByVenue(venueId: String): Flow<List<Quest>>

  /**
   * Fetches a single quest once.
   *
   * @param questId The quest's id.
   * @return The quest, or null if no quest has this id.
   * @throws Exception If the backend refuses the read, as it does another venue's draft.
   */
  suspend fun getQuest(questId: String): Quest?

  /**
   * Stores a new quest under a fresh id, with `createdAt` and `updatedAt` set to the creation time.
   *
   * @param quest The quest to store; its `id`, `createdAt` and `updatedAt` are ignored.
   * @return The new quest's id, or a failure if the write couldn't be issued. Success doesn't wait
   *   for the backend (e.g. offline), so a later rejection isn't reported here.
   */
  suspend fun createQuest(quest: Quest): Result<String>

  /**
   * Overwrites the quest `quest.id` with [quest], keeping the stored `venueId` and `createdAt` and
   * setting `updatedAt` to now. A null `location` or `reward` deletes the stored one, so a null
   * location moves the quest back to its venue. To archive a quest, set [QuestStatus.ARCHIVED].
   *
   * @param quest The new content; its `venueId`, `createdAt` and `updatedAt` are ignored.
   * @return Success, or a failure if the write couldn't be issued. Success doesn't wait for the
   *   backend (e.g. offline), so a later rejection, such as for an unknown id, isn't reported here.
   */
  suspend fun updateQuest(quest: Quest): Result<Unit>
}
