// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepository
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepository
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.ConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepository
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWrites
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWrites
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository

/**
 * Every repository and store the screens use, in one place. A ViewModel's factory takes it instead
 * of reading the `*Provider` objects, so what a screen runs on is decided by the container it is
 * given: [FirebaseAppContainer] in the app, `TestAppContainer` in tests.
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

  /** The writes of the explorer [explorerUid] that the server refused. */
  fun refusedWrites(explorerUid: String): RefusedWrites

  /** The quest writes of the venue [venueUid] that the server refused. */
  fun refusedQuestWrites(venueUid: String): RefusedQuestWrites
}
