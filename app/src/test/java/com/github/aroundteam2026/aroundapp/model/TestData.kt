// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.quest.Reward
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import kotlinx.coroutines.runBlocking

/** Builds a valid, active quest; tests override only the fields they care about. */
fun testQuest(
    id: String = "quest",
    venueId: String = "venue",
    location: Location? = null,
    title: String = "Order the secret menu",
    reward: Reward? = Reward.FreeItem("Coffee", specifics = null),
    minPartySize: Int = QuestLimits.MIN_PARTY_SIZE,
    proofType: ProofType = ProofType.PHOTO,
    status: QuestStatus = QuestStatus.ACTIVE,
    createdAt: Long = 1_000L,
    updatedAt: Long = createdAt,
) =
    Quest(
        id = id,
        venueId = venueId,
        location = location,
        radiusMeters = 50,
        title = title,
        description = "Description",
        requirements = "Requirements",
        proofType = proofType,
        minPartySize = minPartySize,
        reward = reward,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

/** A reward that stops being valid at [expiresAt]. */
fun rewardExpiringAt(expiresAt: Long) = Reward.Other("Free dessert", expiresAt = expiresAt)

/** Builds a placed venue; tests override only the fields they care about. */
fun testVenue(
    id: String = "venue",
    name: String = "Café Lumen",
    location: Location? = Location(46.5220, 6.6330),
    address: String? = null,
    featuredQuestId: String? = null,
) =
    Venue(
        id = id,
        name = name,
        location = location,
        radiusMeters = 50,
        address = address,
        createdAt = 1_000L,
        featuredQuestId = featuredQuestId,
    )

/** A place in Lausanne, for tests that need any valid location. */
val TEST_LOCATION = Location(46.5220, 6.6330)

/** Where a party's proof photo is stored, for tests that show or download it. */
const val TEST_PROOF_PHOTO = "gs://fake-bucket/proofs/reservation-1/photo-1"

/** Display name of the explorer profile [testUsers] holds by default. */
const val TEST_EXPLORER_NAME = "Ada"

/** A user repository holding only the explorer profile of [uid], named [displayName]. */
fun testUsers(uid: String, displayName: String = TEST_EXPLORER_NAME): FakeUserRepository =
    FakeUserRepository().apply {
      runBlocking { createUser(User(uid, displayName, Role.EXPLORER, createdAt = 0L)) }
    }
