// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.quest.ScriptedQuestRepository
import com.github.aroundteam2026.aroundapp.model.testQuest
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.ui.quest.VenueAvatar
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Tests which icon each pin of [MapViewModel] gets: its venue's picture, or the quest flag. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapViewModelPicturesTest {
  private val dispatcher = StandardTestDispatcher()
  private val pictures = FakeUserPictureRepository()
  private val picture = ImageBitmap(1, 1)
  private val lausanne = GeoBounds(south = 46.50, west = 6.60, north = 46.55, east = 6.66)

  /** The venues the repository holds once the view model starts. */
  private var venues = emptyList<Venue>()

  private val viewModel by lazy {
    MapViewModel(
        FakeLocationRepository(null),
        ScriptedQuestRepository.of(
            MutableStateFlow(
                listOf(
                    testQuest(id = "cafe-1", venueId = "cafe"),
                    testQuest(id = "bar-1", venueId = "bar"),
                )
            )
        ),
        FakeVenueRepository(venues),
        FakeConnectivityRepository(),
        clock = { START + dispatcher.scheduler.currentTime },
        pictureRepository = pictures,
        decodePicture = { picture },
    )
  }

  private val state
    get() = viewModel.uiState.value

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  /**
   * The café with an uploaded picture, and the bar without one, both shown on the map; [failure]
   * fails the downloads that follow.
   */
  private suspend fun TestScope.cafeWithAPicture(failure: Throwable? = null): String {
    val location = pictures.upload("cafe", Uri.parse("content://photos/cafe")).getOrThrow()
    pictures.failure = failure
    venues =
        listOf(
            testVenue(id = "cafe", name = "Café Lumen").copy(pictureUrl = location),
            testVenue(id = "bar", name = "Bar Nocturne", location = Location(46.5235, 6.6365)),
        )
    viewModel.onVisibleAreaChanged(lausanne)
    runCurrent()
    return location
  }

  private fun pin(venueId: String) = state.pins.single { it.venueId == venueId }

  private fun nearby(venueId: String) = state.nearby.single { it.venueId == venueId }

  @Test
  fun aVenuesPictureShowsOnItsPinCardAndNearbyQuest() =
      runTest(dispatcher) {
        val location = cafeWithAPicture()

        assertEquals(listOf(location), pictures.downloads)
        assertEquals(VenueAvatar.Picture(picture), pin("cafe").icon)
        assertEquals(VenueAvatar.Picture(picture), pin("cafe").avatar)
        assertEquals(VenueAvatar.Picture(picture), nearby("cafe").avatar)
      }

  @Test
  fun aVenueWithoutAPictureKeepsTheQuestFlagAndItsInitials() =
      runTest(dispatcher) {
        cafeWithAPicture()

        assertEquals(VenueAvatar.QuestFlag, pin("bar").icon)
        assertEquals(VenueAvatar.Initials("BN"), pin("bar").avatar)
        assertEquals(VenueAvatar.Initials("BN"), nearby("bar").avatar)
      }

  @Test
  fun aFailedDownloadKeepsTheQuestFlagAndIsTriedAgainOnResume() =
      runTest(dispatcher) {
        val location = cafeWithAPicture(failure = IOException("offline"))

        assertEquals(VenueAvatar.QuestFlag, pin("cafe").icon)
        assertEquals(VenueAvatar.Initials("CL"), pin("cafe").avatar)

        pictures.failure = null
        viewModel.onResume()
        runCurrent()

        assertEquals(listOf(location, location), pictures.downloads)
        assertEquals(VenueAvatar.Picture(picture), pin("cafe").icon)
      }

  @Test
  fun eachPictureIsDownloadedOnce() =
      runTest(dispatcher) {
        val location = cafeWithAPicture()

        viewModel.onResume()
        runCurrent()

        assertEquals(listOf(location), pictures.downloads)
      }

  private companion object {
    const val START = 1_800_000_000_000L
  }
}
