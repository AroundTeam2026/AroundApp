// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.quest

/**
 * Whether explorers can take this quest at [now], in epoch milliseconds: it is [QuestStatus.ACTIVE]
 * and its reward, if any, never expires or has a [Reward.expiresAt] after [now].
 */
fun Quest.isValidAt(now: Long): Boolean {
  return status == QuestStatus.ACTIVE && reward?.isValidAt(now) != false
}

/** Whether the reward can still be claimed at [now], in epoch milliseconds: it hasn't expired. */
fun Reward.isValidAt(now: Long): Boolean = expiresAt.let { it == null || it > now }

/**
 * The soonest time after [now] at which one of these quests stops being valid because its reward
 * expires, or null if none will. Quests that aren't [QuestStatus.ACTIVE] never count.
 */
fun List<Quest>.nextExpiryAfter(now: Long): Long? {
  val active = filter { it.status == QuestStatus.ACTIVE }
  return active.mapNotNull { it.reward?.expiresAt }.filter { it > now }.minOrNull()
}
