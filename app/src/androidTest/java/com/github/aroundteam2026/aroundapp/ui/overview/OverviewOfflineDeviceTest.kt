// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.quest.Quest
import com.github.aroundteam2026.aroundapp.model.quest.QuestLimits
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.quest.QuestStatus
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.Reservation
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryFirestore
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryFirestore
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.emulatorClient
import com.github.aroundteam2026.aroundapp.testing.signInNewUser
import com.github.aroundteam2026.aroundapp.testing.withTimeoutBlocking
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith

/**
 * Tests that the Quests tab lists the explorer's picked-up quests offline once the app was online
 * (#876), on the Auth and Firestore emulators.
 *
 * The explorer's client keeps its cache on disk, as the app's does, unlike [emulatorClient]'s by
 * default. The test loads the overview online, closes the client as when the app is killed, then
 * opens a new one on the same cache with the network off, as when the app is started again offline.
 * The venue has approved the reservation, so the overview also reads the party's proof, which it
 * only listens to for approved reservations.
 */
@RunWith(AndroidJUnit4::class)
class OverviewOfflineDeviceTest {
  /** Fails a stuck test instead of blocking CI; longer than setUp and the body together. */
  @get:Rule val timeout: Timeout = Timeout.millis(SETUP_TIMEOUT_MS + 2 * TIMEOUT_MS + 5_000L)

  /** The explorer's client with a disk cache, from [setUp]; [cachedClient] replaces it offline. */
  private lateinit var explorerDb: FirebaseFirestore

  private lateinit var explorerUid: String

  /** The ViewModels' store, cleared after each overview so their listeners stop. */
  private val store = ViewModelStore()

  /**
   * Signs in a venue that creates itself and an active quest, and an explorer that picks it up,
   * which the venue approves, waiting until the server has each.
   */
  @Before
  fun setUp() =
      runBlocking<Unit> {
        withTimeout(SETUP_TIMEOUT_MS) {
          val venueId = signInNewUser(VENUE_APP, Role.VENUE)
          val venueDb = emulatorClient(VENUE_APP)
          VenueRepositoryFirestore(venueDb)
              .createVenue(Venue(venueId, VENUE_NAME, Location(46.52, 6.57), 50, null, 0L))
              .getOrThrow()
          val questId = QuestRepositoryFirestore(venueDb).createQuest(quest(venueId)).getOrThrow()
          venueDb.waitForPendingWrites().await()

          // Before signInNewUser, which then saves the profile through this client
          explorerDb = cachedClient()
          explorerDb.clearPersistence().await()
          explorerUid = signInNewUser(EXPLORER_APP, Role.EXPLORER)
          val reservationId =
              ReservationRepositoryFirestore(explorerDb)
                  .createReservation(reservation(questId, venueId), explorerUid)
                  .getOrThrow()
          explorerDb.waitForPendingWrites().await()
          ReservationRepositoryFirestore(venueDb)
              .updateStatus(reservationId, ReservationStatus.APPROVED)
              .getOrThrow()
        }
      }

  @After
  fun tearDown() =
      runBlocking<Unit> {
        store.clear()
        // A client of its own name, closed so the next test starts on a fresh one
        if (::explorerDb.isInitialized) {
          withTimeout(SETUP_TIMEOUT_MS) { explorerDb.terminate().await() }
        }
      }

  /**
   * Bug: the Quests tab, opened offline after the app was online once, fails or shows no quest, as
   * when the quest or its venue is read from the server only, or isn't kept in the cache.
   */
  @Test
  fun overview_openedOfflineAfterBeingOnline_listsThePickedUpQuestFromTheCache() =
      withTimeoutBlocking {
        assertEquals(listOf(EXPECTED), loadedRows(online = true))
        store.clear()
        explorerDb.terminate().await()

        explorerDb = cachedClient()
        explorerDb.disableNetwork().await()

        assertEquals(listOf(EXPECTED), loadedRows(online = false))
      }

  /**
   * The quest title, venue name and status of the overview's rows on [explorerDb], once it lists an
   * approved one or fails; a failure fails the test. The explorer's cache first has the reservation
   * as pending, so waiting for the approval makes sure it is cached before the client is closed.
   */
  private suspend fun loadedRows(online: Boolean): List<Triple<String, String, OverviewRowStatus>> {
    val state =
        overview(online).uiState.first { state ->
          state.status == OverviewStatus.FAILED ||
              state.rows.any { it.status == OverviewRowStatus.APPROVED }
        }
    assertEquals(OverviewStatus.LOADED, state.status)
    return state.rows.map { Triple(it.questTitle, it.venueName, it.status) }
  }

  /** The explorer's overview on [explorerDb], told the device is [online] or not. */
  private fun overview(online: Boolean): OverviewViewModel {
    val factory = viewModelFactory {
      initializer {
        OverviewViewModel(
            explorerUid,
            ReservationRepositoryFirestore(explorerDb),
            QuestRepositoryFirestore(explorerDb),
            VenueRepositoryFirestore(explorerDb),
            PartyRepositoryFirestore(explorerDb),
            CompletionRepositoryFirestore(explorerDb),
            UserRepositoryFirestore(explorerDb),
            FakeConnectivityRepository(online),
            FakeProofUploadQueue(),
        )
      }
    }
    return ViewModelProvider(store, factory)[OverviewViewModel::class.java]
  }

  /**
   * The explorer app's client on the emulator, with the disk cache the app uses. After
   * [FirebaseFirestore.terminate], this returns a new client on the same cache.
   */
  private fun cachedClient(): FirebaseFirestore =
      emulatorClient(EXPLORER_APP, PersistentCacheSettings.newBuilder().build())

  private fun quest(venueId: String) =
      Quest(
          id = "",
          venueId = venueId,
          radiusMeters = 50,
          title = QUEST_TITLE,
          description = "Description",
          requirements = "Requirements",
          proofType = ProofType.PHOTO,
          minPartySize = QuestLimits.MIN_PARTY_SIZE,
          reward = null,
          status = QuestStatus.ACTIVE,
          createdAt = 0L,
          updatedAt = 0L,
      )

  private fun reservation(questId: String, venueId: String) =
      Reservation(
          id = "",
          questId = questId,
          venueId = venueId,
          slotStart = SLOT_START,
          status = ReservationStatus.PENDING,
          createdAt = 0L,
          explorerName = "Test",
      )

  private companion object {
    const val VENUE_APP = "overview-offline-venue"
    const val EXPLORER_APP = "overview-offline-explorer"
    const val QUEST_TITLE = "Offline quest"
    const val VENUE_NAME = "Offline cafe"
    val EXPECTED = Triple(QUEST_TITLE, VENUE_NAME, OverviewRowStatus.APPROVED)

    /** Any slot: the overview keeps a reservation by its status, not its slot. */
    const val SLOT_START = 1_800_000_000_456L
  }
}
