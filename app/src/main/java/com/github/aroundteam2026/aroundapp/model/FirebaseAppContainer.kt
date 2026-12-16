// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.content.Context
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPoster
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStore
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistrationProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationShade
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRegistrarProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStore
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueueProvider
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider

/**
 * The app's container: Firebase's repositories and the phone's own stores, as the `*Provider`
 * objects build them. Each member asks its provider when read, so what a provider shares, or lets
 * an end-to-end test override (the connectivity), stays as it was. The stores that have no provider
 * are built once, on the application context.
 */
class FirebaseAppContainer(context: Context) : AppContainer {
  private val app = context.applicationContext

  override val auth: AuthRepository
    get() = AuthRepositoryProvider.repository

  override val users: UserRepository
    get() = UserRepositoryProvider.repository

  override val venues: VenueRepository
    get() = VenueRepositoryProvider.repository

  override val quests: QuestRepository
    get() = QuestRepositoryProvider.repository

  override val reservations: ReservationRepository
    get() = ReservationRepositoryProvider.repository

  override val parties: PartyRepository
    get() = PartyRepositoryProvider.repository

  override val completions: CompletionRepository
    get() = CompletionRepositoryProvider.repository

  override val presences: PresenceRepository
    get() = PresenceRepositoryProvider.repository

  override val directChats: DirectChatRepository
    get() = DirectChatRepositoryProvider.repository

  override val reservationChats: ReservationChatRepository
    get() = ReservationChatRepositoryProvider.repository

  override val proofPhotos: ProofPhotoRepository
    get() = ProofPhotoRepositoryProvider.repository(app)

  override val userPictures: UserPictureRepository
    get() = UserPictureRepositoryProvider.repository(app)

  override val venuePictures: UserPictureRepository
    get() = UserPictureRepositoryProvider.venueRepository(app)

  override val proofUploadQueue: ProofUploadQueue
    get() = ProofUploadQueueProvider.queue(app)

  override val locations: LocationRepository
    get() = LocationRepositoryProvider.repository(app)

  override val connectivity: ConnectivityRepository
    get() = ConnectivityRepositoryProvider.repository(app)

  override val addressSearch: AddressSearchRepository
    get() = AddressSearchRepositoryProvider.repository(app)

  override val notificationTokens: NotificationTokenRepository
    get() = NotificationTokenRepositoryProvider.repository

  override val notificationRegistration: NotificationRegistration
    get() = NotificationRegistrationProvider.registration

  override val notificationShade: NotificationShade by lazy { NotificationPoster(app) }

  override val notificationPrompts: NotificationPromptStore by lazy {
    NotificationPromptStoreSharedPrefs(app)
  }

  override val onboarding: OnboardingStore by lazy { OnboardingStoreSharedPrefs(app) }

  override val pendingRoles: PendingRoleStore by lazy { PendingRoleStoreSharedPrefs(app) }

  override fun refusedWrites(explorerUid: String): RefusedWrites =
      RefusedWritesProvider.refusedWrites(app, explorerUid)

  override fun refusedQuestWrites(venueUid: String): RefusedQuestWrites =
      RefusedQuestWritesProvider.refusedWrites(app, venueUid)

  override fun forgetRefusedWrites(explorerUid: String) =
      RefusedWritesProvider.forget(app, explorerUid)

  override fun forgetRefusedQuestWrites(venueUid: String) =
      RefusedQuestWritesProvider.forget(app, venueUid)

  override fun startNotificationRegistration() =
      NotificationTokenRegistrarProvider.registrar.start()
}
