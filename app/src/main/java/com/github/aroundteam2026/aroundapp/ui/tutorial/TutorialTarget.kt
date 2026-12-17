// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

/**
 * An element of a real screen that a tutorial step can point at, and whose being on screen a step's
 * condition can read ([TutorialState.visible]). See docs/tutorials.md.
 *
 * Only the names the engine needs so far: #1132 gives each its element's test tag and
 * `Modifier.tutorialTarget(...)`, and #1095 adds the ones its flows point at.
 */
enum class TutorialTarget {
  MAP_TAB,
  NEARBY_QUEST_CARD,
  ACCEPT_QUEST,
  VENUE_QUESTS_TAB,
  NEW_QUEST,
  QUEST_TITLE,
  QUEST_DESCRIPTION,
  QUEST_REQUIREMENTS,
  TEXT_PROOF,
  PUBLISH_QUEST,
  DASHBOARD_TAB,
  APPROVE_BOOKING,
}
