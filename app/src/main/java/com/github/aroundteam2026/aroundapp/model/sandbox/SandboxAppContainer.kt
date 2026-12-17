// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.net.Uri
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchResult
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStore
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.NotificationShade
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The container a tutorial's screens run on, over one [world]: everything is in memory, and only
 * the phone's position and the photos the user picks are read from the real phone.
 *
 * @param world What the tutorial's actors change too, and its steps read.
 * @param uid The tutorial's user, who is signed in from the start.
 * @param realLocations Reads the phone's position.
 * @param defaultLocation Where the user is when the phone can't tell: the map's default.
 * @param readPhoto Reads a photo from the phone, or throws an [java.io.IOException] if it can't.
 */
class SandboxAppContainer(
    world: SandboxWorld,
    uid: String,
    realLocations: LocationRepository,
    defaultLocation: Location,
    readPhoto: suspend (Uri) -> ByteArray,
) : AppContainer {
  private val refusals = SandboxRefusals(world.now)

  override val auth: AuthRepository = SandboxAuthRepository(uid)
  override val users: UserRepository = SandboxUserRepository(world)
  override val venues: VenueRepository = SandboxVenueRepository(world)
  override val quests: QuestRepository = SandboxQuestRepository(world)
  override val reservations: ReservationRepository = SandboxReservationRepository(world)
  override val parties: PartyRepository = SandboxPartyRepository(world)
  override val completions: CompletionRepository = SandboxCompletionRepository(world)
  override val presences: PresenceRepository = SandboxPresenceRepository(world)
  override val directChats: DirectChatRepository = SandboxDirectChatRepository(world)
  override val reservationChats: ReservationChatRepository =
      SandboxReservationChatRepository(world) { auth.currentUserId.value }
  override val proofPhotos: ProofPhotoRepository =
      SandboxProofPhotoRepository(world.proofPhotos, readPhoto)
  override val userPictures: UserPictureRepository = pictures("user-pictures", readPhoto)
  override val venuePictures: UserPictureRepository = pictures("venue-pictures", readPhoto)
  override val proofUploadQueue: ProofUploadQueue = SandboxProofUploadQueue(world)
  override val locations: LocationRepository =
      SandboxLocationRepository(realLocations, defaultLocation)
  override val connectivity: ConnectivityRepository =
      object : ConnectivityRepository {
        // Always online: nothing in a tutorial needs a connection
        override val isOnline: Flow<Boolean> = MutableStateFlow(true)
      }
  override val addressSearch = AddressSearchRepository { _, _ ->
    AddressSearchResult.Found(emptyList())
  }
  override val notificationTokens: NotificationTokenRepository = SandboxNotificationTokenRepository
  override val notificationRegistration: NotificationRegistration = SandboxNotificationRegistration
  override val notificationShade = NotificationShade { _, _ -> }
  override val notificationPrompts: NotificationPromptStore = SandboxNotificationPromptStore
  override val onboarding: OnboardingStore = SandboxOnboardingStore
  override val pendingRoles: PendingRoleStore = SandboxPendingRoleStore()

  override fun refusedWrites(explorerUid: String): RefusedWrites = refusals.ofExplorer(explorerUid)

  override fun refusedQuestWrites(venueUid: String): RefusedQuestWrites = refusals.ofVenue(venueUid)

  override fun forgetRefusedWrites(explorerUid: String) = refusals.forgetExplorer(explorerUid)

  override fun forgetRefusedQuestWrites(venueUid: String) = refusals.forgetVenue(venueUid)

  override fun startNotificationRegistration() = Unit

  private fun pictures(folder: String, readPhoto: suspend (Uri) -> ByteArray) =
      SandboxUserPictureRepository(SandboxProofPhotoRepository(SandboxPhotos(folder), readPhoto))
}
