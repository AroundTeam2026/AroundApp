// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.map

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.github.aroundteam2026.aroundapp.model.chat.FakeDirectChatRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Tests how [NearbyExplorersViewModel] loads the pictures of the explorers it lists. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NearbyExplorersPicturesTest {
  private val dispatcher = StandardTestDispatcher()
  private val here = Location(46.5210, 6.6330)
  private val presences = FakePresenceRepository(now = { START })
  private val users = FakeUserRepository()
  private val fakePictures = FakeUserPictureRepository()
  private val downloads = mutableListOf<String>()
  private val picture = ImageBitmap(1, 1)

  /** The fake, noting each picture asked for. */
  private val pictures =
      object : UserPictureRepository by fakePictures {
        override suspend fun download(location: String): Result<ByteArray> {
          downloads += location
          return fakePictures.download(location)
        }
      }

  private val viewModel by lazy {
    NearbyExplorersViewModel(
        explorerUid = "me",
        locationRepository = FakeLocationRepository(here),
        presenceRepository = presences,
        userRepository = users,
        connectivityRepository = FakeConnectivityRepository(),
        chatRepository = FakeDirectChatRepository(),
        clock = { START },
        pictureRepository = pictures,
        decodePicture = { picture },
    )
  }

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  /** Lena shows herself near the user with an uploaded picture; where it is stored. */
  private suspend fun TestScope.lenaWithAPicture(): String {
    val location = fakePictures.upload("lena", Uri.parse("content://photos/lena")).getOrThrow()
    users.createUser(User("lena", "Lena M.", Role.EXPLORER, createdAt = 0L, location))
    presences.show("lena", here, availableUntil = START + HOUR).getOrThrow()
    viewModel.onLocationPermissionResult(true)
    runCurrent()
    return location
  }

  @Test
  fun inQuestsModeNoPictureIsDownloaded() =
      runTest(dispatcher) {
        lenaWithAPicture()

        viewModel.onExplorersShown(false)
        runCurrent()

        assertEquals(emptyList<String>(), downloads)
        assertEquals(emptyMap<String, ImageBitmap>(), viewModel.pictures.value)
      }

  @Test
  fun inExplorersModeEachPictureIsDownloadedOnceAndKept() =
      runTest(dispatcher) {
        val location = lenaWithAPicture()

        viewModel.onExplorersShown(true)
        runCurrent()
        viewModel.onExplorersShown(false)
        viewModel.onExplorersShown(true)
        runCurrent()

        assertEquals(listOf(location), downloads)
        assertSame(picture, viewModel.pictures.value[location])
      }

  @Test
  fun aFailedDownloadLeavesNoPicture() =
      runTest(dispatcher) {
        val location = lenaWithAPicture()
        fakePictures.failure = IllegalStateException("Offline")

        viewModel.onExplorersShown(true)
        runCurrent()

        assertEquals(listOf(location), downloads)
        assertEquals(emptyMap<String, ImageBitmap>(), viewModel.pictures.value)
      }

  private companion object {
    /** When each test starts, in epoch milliseconds. */
    const val START = 1_764_250_000_000L
    const val HOUR = 3_600_000L
  }
}
