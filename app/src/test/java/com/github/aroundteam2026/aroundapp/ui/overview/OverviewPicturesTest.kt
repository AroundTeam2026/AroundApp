// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.overview

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeCompletionRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import com.github.aroundteam2026.aroundapp.model.reservation.newPendingReservation
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.ui.OFFLINE_HINT_DELAY_MS
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The venues' pictures on the Quests tab (#1074): downloaded once, initials otherwise. */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewPicturesTest {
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

  private val state
    get() = viewModel.uiState.value

  /** The picture the venue uploaded, or null without one. */
  private var venuePicture: String? = null

  private val viewModel by lazy {
    OverviewViewModel(
        EXPLORER,
        reservations,
        FakeQuestRepository(
            initialQuests = listOf("fox", "cake").map { testQuest(id = it, venueId = VENUE_ID) }
        ),
        FakeVenueRepository(
            listOf(testVenue(id = VENUE_ID, name = "Café Lumen").copy(pictureUrl = venuePicture))
        ),
        party,
        FakeCompletionRepository(),
        FakeUserRepository(),
        connectivity,
        FakeProofUploadQueue(),
        pictures,
        decodePicture = { picture },
    )
  }

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

  private suspend fun TestScope.book(questId: String) {
    reservations
        .createReservation(newPendingReservation(questId, VENUE_ID, "Ada", 0L), EXPLORER)
        .getOrThrow()
    viewModel
    runCurrent()
  }

  private fun avatars() = state.rows.map { it.avatar }

  @Test
  fun aRowShowsTheInitialsUntilTheVenuesPictureArrives() = test {
    venuePicture = PICTURE
    book("fox")
    assertEquals(listOf(INITIALS), avatars())

    arrival.complete(Unit)
    runCurrent()

    assertEquals(listOf(VenueAvatar.Picture(picture)), avatars())
  }

  @Test
  fun aVenuesPictureIsDownloadedOnceForAllItsRows() = test {
    venuePicture = PICTURE
    arrival.complete(Unit)
    book("fox")
    book("cake")

    assertEquals(List(2) { VenueAvatar.Picture(picture) }, avatars())
    assertEquals(listOf(PICTURE), downloads)
  }

  @Test
  fun aVenueWithoutAPictureShowsItsInitials() = test {
    arrival.complete(Unit)
    book("fox")

    assertEquals(listOf(INITIALS), avatars())
    assertEquals(emptyList<String>(), downloads)
  }

  @Test
  fun aPictureThatFailsLeavesTheInitialsAndIsTriedAgain() = test {
    venuePicture = PICTURE
    failure = IOException("offline")
    arrival.complete(Unit)
    book("fox")
    assertEquals(OverviewStatus.LOADED, state.status)
    assertEquals(listOf(INITIALS), avatars())

    failure = null
    book("cake")

    assertEquals(List(2) { VenueAvatar.Picture(picture) }, avatars())
    assertEquals(listOf(PICTURE, PICTURE), downloads)
  }

  @Test
  fun aPictureThatFailedOfflineIsTriedAgainBackOnline() = test {
    venuePicture = PICTURE
    failure = IOException("offline")
    arrival.complete(Unit)
    connectivity.online.value = false
    book("fox")
    advanceTimeBy(OFFLINE_HINT_DELAY_MS + 1)
    assertTrue(state.offline)
    assertEquals(listOf(INITIALS), avatars())

    failure = null
    connectivity.online.value = true
    runCurrent()

    assertEquals(listOf(VenueAvatar.Picture(picture)), avatars())
    assertEquals(listOf(PICTURE, PICTURE), downloads)
  }

  private companion object {
    const val EXPLORER = "explorer"
    const val PICTURE = "gs://bucket/venue-pictures/venue/1"
    val INITIALS = VenueAvatar.Initials("CL")
  }
}
