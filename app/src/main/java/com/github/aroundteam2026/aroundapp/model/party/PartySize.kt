// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import com.github.aroundteam2026.aroundapp.model.quest.Quest

/**
 * Whether a party of at least [minPartySize] people must have exactly that many: when [exact] is
 * set, and at [MAX_PARTY_SIZE] too, where no bigger party can join, so "at least 10" means "exactly
 * 10" (#1101).
 */
fun isExactPartySize(minPartySize: Int, exact: Boolean): Boolean =
    exact || minPartySize >= MAX_PARTY_SIZE

/**
 * Whether this quest's party must have exactly [Quest.minPartySize] people ([isExactPartySize]).
 */
val Quest.hasExactPartySize: Boolean
  get() = isExactPartySize(minPartySize, exactPartySize)

/**
 * The most explorers that can be [PartyMemberStatus.JOINED] in a party for this quest: its
 * [Quest.minPartySize] if the size is exact, [MAX_PARTY_SIZE] otherwise, and never more than
 * [MAX_PARTY_SIZE]. Joining a party that already has this many is refused, as by the rules.
 */
val Quest.partyCapacity: Int
  get() = if (exactPartySize) minOf(minPartySize, MAX_PARTY_SIZE) else MAX_PARTY_SIZE

/**
 * Whether a party of [joined] explorers has the size this quest asks for: exactly or at least
 * [Quest.minPartySize]. The rules let the venue approve a reservation only then; a member leaving
 * afterwards can take it below this size, and it stays approved.
 */
fun Quest.meetsPartySize(joined: Int): Boolean =
    if (exactPartySize) joined == minPartySize else joined >= minPartySize
