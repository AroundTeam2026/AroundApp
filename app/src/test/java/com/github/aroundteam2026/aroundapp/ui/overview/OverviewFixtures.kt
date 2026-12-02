// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar

/** 15 January 2027, 08:00 UTC: the slot of [testOverviewRow] unless given. */
const val TEST_SLOT = 1_800_000_000_000L

/**
 * The quest "Find the hidden fox" at "Café Lumen", as a row of the overview; tests override only
 * the fields they care about. Shared so every overview test uses the same row.
 */
fun testOverviewRow(
    id: String = RESERVATION_ID,
    venueId: String = VENUE_ID,
    questId: String = "fox",
    status: OverviewRowStatus = OverviewRowStatus.WAITING,
    partySize: Int = 1,
    address: String? = "Rue du Pont 1",
    reward: Reward? = Reward.FreeItem("Coffee", specifics = null),
    slotStart: Long = TEST_SLOT,
) =
    OverviewRow(
        reservationId = id,
        questId = questId,
        venueId = venueId,
        questTitle = "Find the hidden fox",
        reward = reward,
        venueName = "Café Lumen",
        address = address,
        avatar = VenueAvatar.Initials("CL"),
        slotStart = slotStart,
        partySize = partySize,
        status = status,
    )
