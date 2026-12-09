// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.reservation

/**
 * A party as an explorer who hasn't joined it sees it, e.g. after typing its party code. The count
 * is the reservation's `joinedCount`, since only the party's members and venue read memberships.
 *
 * @property reservation The party's reservation, with its quest, venue and status.
 * @property joinedCount How many explorers are joined in the party, the creator included.
 */
data class PartyPreview(val reservation: Reservation, val joinedCount: Int)
