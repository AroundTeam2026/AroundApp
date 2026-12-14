// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import android.net.Uri

/**
 * Routes of the explorer's and the venue's screens, kept in one place so that every screen
 * navigates with the same names. The tabs' own routes are in [Tab] and [VenueTab], and those of the
 * venue's setup in [VenueOnboardingRoutes].
 *
 * Explorer routes are registered in [AroundApp]'s NavHost. Venue routes belong to the venue's own
 * NavHost, where [venueDestinations] registers them, so an explorer can't reach them.
 */
object Routes {
  /** Argument of [VENUE_PAGE]: the venue's id, equal to its owner's uid. */
  const val VENUE_ID = "venueId"

  /**
   * Optional argument of [VENUE_PAGE]: a quest of the venue whose details the page opens at once,
   * as when the explorer taps its card on the Quests tab.
   */
  const val QUEST_ID = "questId"

  /**
   * Optional argument of [VENUE_PAGE]: a quest of the venue the page scrolls to and picks, without
   * opening its details, as when the explorer taps its card on the map.
   */
  const val FOCUS_QUEST_ID = "focusQuestId"

  private const val VENUE_PAGE_PREFIX = "venue_page"

  /**
   * A venue's page, with its quests, or with the details of [QUEST_ID] open when given, or scrolled
   * to [FOCUS_QUEST_ID] when given. Build the route to one venue with [venuePage].
   */
  const val VENUE_PAGE =
      "$VENUE_PAGE_PREFIX/{$VENUE_ID}?$QUEST_ID={$QUEST_ID}&$FOCUS_QUEST_ID={$FOCUS_QUEST_ID}"

  /**
   * Argument of [COMPLETE_QUEST]: the id of the reservation whose quest the explorer completes; and
   * of [VENUE_CHAT]: the id of the reservation whose chat the venue reads.
   */
  const val RESERVATION_ID = "reservationId"

  /** Argument of [COMPLETE_QUEST]: the name of the quest's venue, which the screen shows. */
  const val VENUE_NAME = "venueName"

  private const val COMPLETE_QUEST_PREFIX = "complete_quest"

  /**
   * The screen where the explorer sends the proof of an approved reservation's quest. Build the
   * route to one reservation with [completeQuest].
   */
  const val COMPLETE_QUEST = "$COMPLETE_QUEST_PREFIX/{$RESERVATION_ID}?$VENUE_NAME={$VENUE_NAME}"

  /** Argument of [CHAT]: the id of the chat. */
  const val CHAT_ID = "chatId"

  private const val CHAT_PREFIX = "chat"

  /** The screen of one direct chat. Build the route to one chat with [chat]. */
  const val CHAT = "$CHAT_PREFIX/{$CHAT_ID}"

  /** The explorer's open chats, "My chats" (#736), opened from the map. */
  const val MY_CHATS = "my_chats"

  /**
   * Optional argument of [JOIN_PARTY]: a party code the screen opens with, filled in, as when the
   * explorer taps one in a chat message (#742).
   */
  const val PARTY_CODE = "partyCode"

  private const val JOIN_PARTY_PREFIX = "join_party"

  /**
   * The screen where an explorer types a party code to join the party it leads to, with
   * [PARTY_CODE] filled in when given. Build the route with [joinParty].
   */
  const val JOIN_PARTY = "$JOIN_PARTY_PREFIX?$PARTY_CODE={$PARTY_CODE}"

  /** The explorer's completed quests, opened from their Profile (#739). */
  const val HISTORY = "quest_history"

  /** The venue's home, with its tabs ([VenueHome]). */
  const val VENUE_HOME = "venue_home"

  /** The form where a venue creates a quest. */
  const val CREATE_QUEST = "create_quest"

  private const val EDIT_QUEST_PREFIX = "edit_quest"

  /**
   * The form where a venue edits its quest [QUEST_ID]. Build the route to one quest with
   * [editQuest].
   */
  const val EDIT_QUEST = "$EDIT_QUEST_PREFIX/{$QUEST_ID}"

  /**
   * A "Coming soon" stub from before the dashboard was built. The dashboard is now a tab of
   * [VenueHome], [VenueTab.DASHBOARD], and the app never opens this route.
   */
  const val DASHBOARD = "venue_dashboard"

  /** The venue's open chats, reached from the Dashboard within [VENUE_HOME]'s tabs. */
  const val VENUE_MESSAGES = "venue_messages"

  private const val VENUE_CHAT_PREFIX = "venue_chat"

  /**
   * The chat of the approved reservation [RESERVATION_ID], as the venue sees it (#874), within
   * [VENUE_HOME]'s tabs. Build the route to one reservation with [venueChat].
   */
  const val VENUE_CHAT = "$VENUE_CHAT_PREFIX/{$RESERVATION_ID}"

  /** Argument of [REVIEW_PROOF]: the id of the completion whose proof the venue reviews. */
  const val COMPLETION_ID = "completionId"

  private const val REVIEW_PROOF_PREFIX = "review_proof"

  /** The screen where a venue reviews one proof. Build the route to one with [reviewProof]. */
  const val REVIEW_PROOF = "$REVIEW_PROOF_PREFIX/{$COMPLETION_ID}"

  /** Routes of the explorer's screens, registered in [AroundApp]. */
  val EXPLORER = listOf(VENUE_PAGE, COMPLETE_QUEST, JOIN_PARTY, HISTORY, CHAT, MY_CHATS)

  /**
   * Routes of the venue's screens, registered in [venueDestinations] except for [DASHBOARD], and
   * for [VENUE_MESSAGES] and [VENUE_CHAT], which [VenueHome] registers within its tabs.
   */
  val VENUE =
      listOf(
          VENUE_HOME,
          CREATE_QUEST,
          EDIT_QUEST,
          DASHBOARD,
          VENUE_MESSAGES,
          VENUE_CHAT,
          REVIEW_PROOF,
      )

  /** Every route above. */
  val ALL = EXPLORER + VENUE

  /**
   * The route to one venue's page.
   *
   * @param venueId id of the venue; it is encoded, so it may contain any character.
   * @param questId id of a quest of the venue whose details the page opens at once, or null for the
   *   page's list of quests; encoded too.
   * @param focusQuestId id of a quest of the venue the page's list scrolls to and picks, or null;
   *   encoded too.
   * @throws IllegalArgumentException if [venueId] is blank, which no route could match.
   */
  fun venuePage(venueId: String, questId: String? = null, focusQuestId: String? = null): String {
    require(venueId.isNotBlank()) { "A venue page needs a venue id" }
    val query =
        listOfNotNull(
                questId?.let { "$QUEST_ID=${Uri.encode(it)}" },
                focusQuestId?.let { "$FOCUS_QUEST_ID=${Uri.encode(it)}" },
            )
            .joinToString("&")
    val page = "$VENUE_PAGE_PREFIX/${Uri.encode(venueId)}"
    return if (query.isEmpty()) page else "$page?$query"
  }

  /**
   * The route to the form editing one quest.
   *
   * @param questId id of the quest; it is encoded, so it may contain any character.
   * @throws IllegalArgumentException if [questId] is blank, which no route could match.
   */
  fun editQuest(questId: String): String {
    require(questId.isNotBlank()) { "Editing a quest needs a quest id" }
    return "$EDIT_QUEST_PREFIX/${Uri.encode(questId)}"
  }

  /**
   * The route to the Review proof screen of one completion.
   *
   * @param completionId id of the completion; it is encoded, so it may contain any character.
   * @throws IllegalArgumentException if [completionId] is blank, which no route could match.
   */
  fun reviewProof(completionId: String): String {
    require(completionId.isNotBlank()) { "A proof to review needs a completion id" }
    return "$REVIEW_PROOF_PREFIX/${Uri.encode(completionId)}"
  }

  /**
   * The route to the chat [chatId].
   *
   * @param chatId id of the chat; it is encoded, so it may contain any character.
   * @throws IllegalArgumentException if [chatId] is blank, which no route could match.
   */
  fun chat(chatId: String): String {
    require(chatId.isNotBlank()) { "A chat needs an id" }
    return "$CHAT_PREFIX/${Uri.encode(chatId)}"
  }

  /**
   * The route to the venue's chat of one reservation.
   *
   * @param reservationId id of the approved reservation; it is encoded, so it may contain any
   *   character.
   * @throws IllegalArgumentException if [reservationId] is blank, which no route could match.
   */
  fun venueChat(reservationId: String): String {
    require(reservationId.isNotBlank()) { "A venue's chat needs a reservation id" }
    return "$VENUE_CHAT_PREFIX/${Uri.encode(reservationId)}"
  }

  /**
   * The route to the Join a party screen.
   *
   * @param code a party code the screen opens with, filled in, or null for an empty field; it is
   *   encoded, so it may contain any character.
   */
  fun joinParty(code: String? = null): String =
      if (code == null) JOIN_PARTY_PREFIX else "$JOIN_PARTY_PREFIX?$PARTY_CODE=${Uri.encode(code)}"

  /**
   * The route to completing the quest of one reservation.
   *
   * @param reservationId id of the approved reservation; it is encoded, so it may contain any
   *   character.
   * @param venueName name of the quest's venue, shown on the screen; encoded too.
   * @throws IllegalArgumentException if [reservationId] is blank, which no route could match.
   */
  fun completeQuest(reservationId: String, venueName: String): String {
    require(reservationId.isNotBlank()) { "Completing a quest needs a reservation id" }
    return "$COMPLETE_QUEST_PREFIX/${Uri.encode(reservationId)}?$VENUE_NAME=${Uri.encode(venueName)}"
  }
}
