// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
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

/**
 * Every repository and store the screens use, in one place. A ViewModel's factory takes it instead
 * of reading the `*Provider` objects, so what a screen runs on is decided by the container it is
 * given: [FirebaseAppContainer] in the app, `SandboxAppContainer` in a tutorial, `TestAppContainer`
 * in tests.
 *
 * It lives as long as the app's process, and is not tied to a signed-in user: the screens that come
 * before sign-in use it too. What is kept per user is asked for by uid.
 */
interface AppContainer {
  val auth: AuthRepository
  val users: UserRepository
  val venues: VenueRepository
  val quests: QuestRepository
  val reservations: ReservationRepository
  val parties: PartyRepository
  val completions: CompletionRepository
  val presences: PresenceRepository
  val directChats: DirectChatRepository
  val reservationChats: ReservationChatRepository

  /** Where explorers' proof photos are stored. */
  val proofPhotos: ProofPhotoRepository

  /** Explorers' profile pictures. */
  val userPictures: UserPictureRepository

  /** Venues' profile pictures, stored apart from the explorers' ones. */
  val venuePictures: UserPictureRepository

  /** The proofs waiting to be uploaded. */
  val proofUploadQueue: ProofUploadQueue
  val locations: LocationRepository
  val connectivity: ConnectivityRepository
  val addressSearch: AddressSearchRepository

  /** Where the phone's notification IDs are saved for whoever is signed in. */
  val notificationTokens: NotificationTokenRepository

  /** Registers this phone for notifications and gives the ID it is registered under. */
  val notificationRegistration: NotificationRegistration

  /** The notifications shown on the phone, which a screen dismisses once they are read. */
  val notificationShade: NotificationShade

  /** Whether the explanation before Android's notification permission was answered. */
  val notificationPrompts: NotificationPromptStore

  /** Which accounts have seen the first-run pages on this phone. */
  val onboarding: OnboardingStore

  /** The account type chosen at registration, until the profile is saved. */
  val pendingRoles: PendingRoleStore

  /** The writes of the explorer [explorerUid] that the server refused. */
  fun refusedWrites(explorerUid: String): RefusedWrites

  /** The quest writes of the venue [venueUid] that the server refused. */
  fun refusedQuestWrites(venueUid: String): RefusedQuestWrites

  /**
   * Forgets the refused writes of the explorer [explorerUid], as when they sign out: whoever signs
   * in next on this phone starts clean.
   */
  fun forgetRefusedWrites(explorerUid: String)

  /** Forgets the refused quest writes of the venue [venueUid], as when it signs out. */
  fun forgetRefusedQuestWrites(venueUid: String)

  /**
   * Starts registering the phone for notifications at each sign-in. Only the first call counts, so
   * a recreated activity doesn't register again.
   */
  fun startNotificationRegistration()
}
