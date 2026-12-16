// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.ui.dashboard.VenueDashboardViewModel
import com.github.aroundteam2026.aroundapp.ui.map.MapViewModel
import com.github.aroundteam2026.aroundapp.ui.map.NearbyAcceptViewModel
import com.github.aroundteam2026.aroundapp.ui.navigation.OfflineBannerViewModel
import com.github.aroundteam2026.aroundapp.ui.overview.OverviewViewModel
import com.github.aroundteam2026.aroundapp.ui.quest.create.CreateQuestViewModel
import com.github.aroundteam2026.aroundapp.ui.quest.list.VenueQuestsViewModel
import com.github.aroundteam2026.aroundapp.ui.venue.VenueAreaViewModel
import com.github.aroundteam2026.aroundapp.ui.venue.VenueProfileViewModel
import com.github.aroundteam2026.aroundapp.ui.venuepage.VenuePageViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The factories that have no test of their own build their ViewModel from the container alone, the
 * fakes' here, with no application in the creation extras and nothing from Firebase. The paused
 * main dispatcher keeps the ViewModels from starting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AppContainerFactoriesTest {
  private val container = TestAppContainer(auth = FakeAuthRepository(signedInUserId = UID))

  private val dispatcher = StandardTestDispatcher()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private inline fun <reified T : ViewModel> assertBuilds(factory: ViewModelProvider.Factory) {
    val viewModel = factory.create(T::class.java, MutableCreationExtras())

    assertTrue(viewModel is T)
  }

  @Test fun theMapsViewModelIsBuilt() = assertBuilds<MapViewModel>(MapViewModel.factory(container))

  @Test
  fun theNearbyAcceptViewModelIsBuilt() =
      assertBuilds<NearbyAcceptViewModel>(NearbyAcceptViewModel.factory(container, UID))

  @Test
  fun theOverviewViewModelIsBuilt() =
      assertBuilds<OverviewViewModel>(OverviewViewModel.factory(container, UID))

  @Test
  fun theVenuePageViewModelIsBuilt() =
      assertBuilds<VenuePageViewModel>(VenuePageViewModel.factory(container, "venue", UID))

  @Test
  fun theVenueAreaViewModelIsBuilt() =
      assertBuilds<VenueAreaViewModel>(VenueAreaViewModel.factory(container, "venue"))

  @Test
  fun theCreateQuestViewModelIsBuilt() =
      assertBuilds<CreateQuestViewModel>(CreateQuestViewModel.factory(container))

  @Test
  fun theVenueQuestsViewModelIsBuilt() =
      assertBuilds<VenueQuestsViewModel>(VenueQuestsViewModel.factory(container))

  @Test
  fun theVenueDashboardViewModelIsBuilt() =
      assertBuilds<VenueDashboardViewModel>(VenueDashboardViewModel.factory(container))

  @Test
  fun theVenueProfileViewModelIsBuilt() =
      assertBuilds<VenueProfileViewModel>(VenueProfileViewModel.factory(container))

  /** The only factory that reads venuePictures: a mix-up with userPictures would go unseen. */
  @Test
  fun theVenueProfileLoadsItsPictureFromTheVenuesPictures() =
      runTest(dispatcher) {
        val picture = "gs://fake-bucket/venue-pictures/$UID/1"
        val venueContainer =
            TestAppContainer(
                auth = FakeAuthRepository(signedInUserId = UID),
                venues =
                    FakeVenueRepository(listOf(testVenue(id = UID).copy(pictureUrl = picture))),
            )
        val viewModel =
            VenueProfileViewModel.factory(venueContainer)
                .create(VenueProfileViewModel::class.java, MutableCreationExtras())

        backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(listOf(picture), venueContainer.venuePictures.downloads)
        assertTrue(venueContainer.userPictures.downloads.isEmpty())
      }

  @Test
  fun theOfflineBannerViewModelIsBuilt() =
      assertBuilds<OfflineBannerViewModel>(OfflineBannerViewModel.factory(container))

  private companion object {
    const val UID = "user-1"
  }
}
