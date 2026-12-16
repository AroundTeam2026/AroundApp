// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.completion

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.TEST_EXPLORER_NAME
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofPhotoRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationStatus
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The venue's picture in Submit proof's header (#1108): downloaded once, initials otherwise. */
@OptIn(ExperimentalCoroutinesApi::class)
class CompletionVenuePictureTest {
  private val dispatcher = StandardTestDispatcher()
  private val party = FakePartyRepository { 0L }
  private val reservations = FakeReservationRepository({ 0L }, party)
  private val connectivity = FakeConnectivityRepository()
  private val picture = mockk<ImageBitmap>()

  /** Each picture asked for, in order. */
  private val downloads = mutableListOf<String>()

  /** Holds the downloads until completed. */
  private val arrival = CompletableDeferred<Unit>()
  private var failure: Throwable? = null
  private val pictures =
      object : UserPictureRepository {
        override suspend fun upload(uid: String, photo: Uri): Result<String> = error("Not used")

        override suspend fun download(location: String): Result<ByteArray> {
          downloads += location
          arrival.await()
          return failure?.let { Result.failure(it) } ?: Result.success(byteArrayOf(1))
        }
      }

  /** The picture the venue uploaded, or null without one. */
  private var venuePicture: String? = null

  /** The venues the ViewModel reads: the venue with [venuePicture], unless a test replaces it. */
  private var venues: VenueRepository? = null

  private val viewModel by lazy {
    CompletionViewModel(
        reservationId,
        EXPLORER,
        reservations,
        FakeQuestRepository(initialQuests = listOf(testQuest(id = "fox", venueId = VENUE_ID))),
        venues
            ?: FakeVenueRepository(
                listOf(testVenue(id = VENUE_ID).copy(pictureUrl = venuePicture))
            ),
        FakeLocationRepository(null),
        FakeCompletionRepository { 0L },
        FakeProofPhotoRepository(),
        connectivity,
        FakeProofUploadQueue(),
        discardPhoto = { true },
        discardStalePhotos = { 0 },
        shrinkPhoto = { it },
        pictureRepository = pictures,
        decodePicture = { picture },
    )
  }

  private val state
    get() = viewModel.uiState.value

  private lateinit var reservationId: String

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  /** Opens the completion of an approved reservation of the venue's quest. */
  private suspend fun TestScope.open() {
    reservationId =
        reservations
            .createReservation(
                newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, 0L),
                EXPLORER,
            )
            .getOrThrow()
    reservations.updateStatus(reservationId, ReservationStatus.APPROVED).getOrThrow()
    viewModel
    runCurrent()
  }

  @Test
  fun theHeaderShowsTheVenuesPictureOnceDownloaded() = test {
    venuePicture = PICTURE
    open()
    assertEquals(CompletionFormStatus.READY, state.status)
    assertNull(state.venuePicture)

    arrival.complete(Unit)
    runCurrent()

    assertSame(picture, state.venuePicture)
    assertEquals(listOf(PICTURE), downloads)
  }

  @Test
  fun aVenueWithoutAPictureDownloadsNothing() = test {
    arrival.complete(Unit)
    open()

    assertNull(state.venuePicture)
    assertEquals(emptyList<String>(), downloads)
  }

  // The reservations' listener emits again on any change, but the venue stays the same
  @Test
  fun theVenueIsReadOnceAsTheReservationsChange() = test {
    var reads = 0
    val stored = FakeVenueRepository(listOf(testVenue(id = VENUE_ID).copy(pictureUrl = PICTURE)))
    venues =
        object : VenueRepository by stored {
          override suspend fun getVenue(venueId: String): Venue? {
            reads++
            return stored.getVenue(venueId)
          }
        }
    arrival.complete(Unit)
    open()

    reservations
        .createReservation(newPendingReservation("fox", VENUE_ID, TEST_EXPLORER_NAME, 0L), EXPLORER)
        .getOrThrow()
    runCurrent()

    assertSame(picture, state.venuePicture)
    assertEquals(1, reads)
    assertEquals(listOf(PICTURE), downloads)
  }

  @Test
  fun aVenueThatCantBeReadKeepsTheInitials() = test {
    venues =
        object : VenueRepository by FakeVenueRepository() {
          override suspend fun getVenue(venueId: String): Venue? = throw IOException("offline")
        }
    arrival.complete(Unit)
    open()

    assertEquals(CompletionFormStatus.READY, state.status)
    assertNull(state.venuePicture)
    assertEquals(emptyList<String>(), downloads)
  }

  @Test
  fun aPictureThatFailedOfflineIsTriedAgainBackOnline() = test {
    venuePicture = PICTURE
    failure = IOException("offline")
    arrival.complete(Unit)
    connectivity.online.value = false
    open()
    advanceTimeBy(OFFLINE_HINT_DELAY_MS + 1)
    runCurrent()
    assertTrue(state.offline)
    assertNull(state.venuePicture)

    failure = null
    connectivity.online.value = true
    runCurrent()

    assertSame(picture, state.venuePicture)
    assertEquals(listOf(PICTURE, PICTURE), downloads)
  }

  // #1110's review: a venue that couldn't be read offline isn't left on its initials for good
  @Test
  fun aVenueThatFailedOfflineIsReadAgainBackOnline() = test {
    var reads = 0
    var readFails = true
    val stored = FakeVenueRepository(listOf(testVenue(id = VENUE_ID).copy(pictureUrl = PICTURE)))
    venues =
        object : VenueRepository by stored {
          override suspend fun getVenue(venueId: String): Venue? {
            reads++
            if (readFails) throw IOException("offline")
            return stored.getVenue(venueId)
          }
        }
    arrival.complete(Unit)
    connectivity.online.value = false
    open()
    advanceTimeBy(OFFLINE_HINT_DELAY_MS + 1)
    runCurrent()
    assertNull(state.venuePicture)

    readFails = false
    connectivity.online.value = true
    runCurrent()
    assertSame(picture, state.venuePicture)

    // Once read, the venue isn't read again on the next reconnection
    connectivity.online.value = false
    advanceTimeBy(OFFLINE_HINT_DELAY_MS + 1)
    connectivity.online.value = true
    runCurrent()
    assertEquals(2, reads)
    assertEquals(listOf(PICTURE), downloads)
  }

  private companion object {
    const val EXPLORER = "explorer"
    const val PICTURE = "gs://bucket/venue-pictures/venue/1"
  }
}
