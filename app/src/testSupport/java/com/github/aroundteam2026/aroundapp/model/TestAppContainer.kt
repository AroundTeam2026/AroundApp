// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import com.github.aroundteam2026.aroundapp.model.address.FakeAddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationPromptStore
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationShade
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.onboarding.FakeOnboardingStore
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeRefusedQuestWritesStore
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeRefusedWritesStore
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.user.FakePendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository

/**
 * An [AppContainer] of fakes, for screen and ViewModel tests. Each member is the fake itself, so a
 * test reads and scripts it through the container, or passes its own in the constructor.
 */
class TestAppContainer(
    override val auth: FakeAuthRepository = FakeAuthRepository(),
    override val users: FakeUserRepository = FakeUserRepository(),
    override val venues: FakeVenueRepository = FakeVenueRepository(),
    override val quests: FakeQuestRepository = FakeQuestRepository(),
    override val reservations: FakeReservationRepository = FakeReservationRepository(),
    override val parties: FakePartyRepository = FakePartyRepository(),
    override val completions: FakeCompletionRepository = FakeCompletionRepository(),
    override val presences: FakePresenceRepository = FakePresenceRepository(),
    override val directChats: FakeDirectChatRepository = FakeDirectChatRepository(),
    // No one is signed in to the chat by default: a test that sends a message sets its sender
    override val reservationChats: FakeReservationChatRepository =
        FakeReservationChatRepository(currentUid = ""),
    override val proofPhotos: FakeProofPhotoRepository = FakeProofPhotoRepository(),
    override val userPictures: FakeUserPictureRepository = FakeUserPictureRepository(),
    override val venuePictures: FakeUserPictureRepository = FakeUserPictureRepository(),
    override val proofUploadQueue: FakeProofUploadQueue = FakeProofUploadQueue(),
    override val locations: FakeLocationRepository = FakeLocationRepository(location = null),
    override val connectivity: FakeConnectivityRepository = FakeConnectivityRepository(),
    override val addressSearch: FakeAddressSearchRepository = FakeAddressSearchRepository(),
    override val notificationTokens: FakeNotificationTokenRepository =
        FakeNotificationTokenRepository(),
    override val notificationRegistration: FakeNotificationRegistration =
        FakeNotificationRegistration(),
    override val notificationShade: FakeNotificationShade = FakeNotificationShade(),
    override val notificationPrompts: FakeNotificationPromptStore = FakeNotificationPromptStore(),
    override val onboarding: FakeOnboardingStore = FakeOnboardingStore(),
    override val pendingRoles: FakePendingRoleStore = FakePendingRoleStore(),
) : AppContainer {
  private val explorersRefusedWrites = mutableMapOf<String, RefusedWrites>()
  private val venuesRefusedWrites = mutableMapOf<String, RefusedQuestWrites>()

  override fun refusedWrites(explorerUid: String) =
      explorersRefusedWrites.getOrPut(explorerUid) { RefusedWrites(FakeRefusedWritesStore()) }

  override fun refusedQuestWrites(venueUid: String) =
      venuesRefusedWrites.getOrPut(venueUid) { RefusedQuestWrites(FakeRefusedQuestWritesStore()) }

  /** The uids whose refused writes were forgotten, explorers' and venues' alike, in order. */
  val forgotten = mutableListOf<String>()

  override fun forgetRefusedWrites(explorerUid: String) {
    explorersRefusedWrites.remove(explorerUid)
    forgotten += explorerUid
  }

  override fun forgetRefusedQuestWrites(venueUid: String) {
    venuesRefusedWrites.remove(venueUid)
    forgotten += venueUid
  }

  /** How many times [startNotificationRegistration] was called. */
  var notificationRegistrationStarts = 0
    private set

  override fun startNotificationRegistration() {
    notificationRegistrationStarts++
  }
}
