// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import com.github.aroundteam2026.aroundapp.model.WriteConfirmation
import com.github.aroundteam2026.aroundapp.model.party.PartyMember
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import kotlinx.coroutines.flow.Flow

/**
 * [PartyRepository] of a tutorial, on the parties of [world]. Every join is confirmed at once, so
 * no membership ever has [PartyMember.pendingWrite] set.
 */
class SandboxPartyRepository(private val world: SandboxWorld) : PartyRepository {
  override suspend fun join(reservationId: String, uid: String): Result<WriteConfirmation> =
      world.joinParty(reservationId, uid).map { WriteConfirmation.CONFIRMED }

  override suspend fun withdraw(reservationId: String, uid: String): Result<Unit> =
      world.leaveParty(reservationId, uid)

  override fun observeMembers(reservationId: String): Flow<List<PartyMember>> = world.observe {
    it.members.filter { member -> member.reservationId == reservationId }
  }

  override fun observeMembership(reservationId: String, uid: String): Flow<PartyMember?> =
      world.observe {
        it.member(reservationId, uid)
      }
}
