// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.test.core.app.ApplicationProvider
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.location.LocationRepository
import com.github.aroundteam2026.aroundapp.model.onboarding.FakeOnboardingStore
import com.github.aroundteam2026.aroundapp.model.sandbox.SandboxSnapshot
import com.github.aroundteam2026.aroundapp.model.testVenue
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.ui.map.DEFAULT_MAP_CENTER
import java.io.ByteArrayInputStream
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Tests how a tutorial starts and ends. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TutorialSessionViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before fun setUp() = Dispatchers.setMain(dispatcher)

  @After fun tearDown() = Dispatchers.resetMain()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val progress = FakeOnboardingStore()
  private val here = Location(47.3769, 8.5417)

  /** A flow whose only step [done] decides, with a café where the user is. */
  private fun flow(done: Boolean = false) =
      tutorial("flow", version = 1, role = Role.EXPLORER) {
        title(android.R.string.ok)
        scenario { origin, player, string ->
          val name = "$player ${string(android.R.string.ok)}"
          SandboxSnapshot(venues = listOf(testVenue(name = name, location = origin)))
        }
        step(android.R.string.copy) { done }
      }

  private fun tutorials(
      locations: LocationRepository = FakeLocationRepository(location = here),
  ) = TutorialSessionViewModel("ada", progress, locations, { byteArrayOf() }, { "string $it" })

  private fun TutorialSessionViewModel.session() =
      (state.value as TutorialSessionState.Playing).session

  @Test
  fun theWorldIsBuiltAroundTheUser_whoStaysThere() =
      runTest(dispatcher) {
        val tutorials = tutorials()
        tutorials.start(flow())
        assertEquals(TutorialSessionState.Starting, tutorials.state.value)
        advanceUntilIdle()

        val cafe = tutorials.session().world.state.value.venues.single()
        assertEquals(here, cafe.location)
        assertEquals("ada string ${android.R.string.ok}", cafe.name)
        assertEquals(here, tutorials.session().container.locations.currentLocation())
        assertEquals(here, tutorials.session().container.locations.currentPreciseLocation())
      }

  @Test
  fun aPhoneThatTakesTooLongToFindItselfStartsAtTheMapsDefault() =
      runTest(dispatcher) {
        val lost =
            object : LocationRepository {
              override suspend fun currentLocation() = awaitCancellation()

              override suspend fun currentPreciseLocation() = awaitCancellation()
            }
        val tutorials = tutorials(lost)
        tutorials.start(flow())
        advanceTimeBy(TutorialSessionViewModel.POSITION_TIMEOUT - 1.milliseconds)
        assertEquals(TutorialSessionState.Starting, tutorials.state.value)
        advanceTimeBy(1.milliseconds)
        runCurrent()

        val session = tutorials.session()
        assertEquals(DEFAULT_MAP_CENTER, session.world.state.value.venues.single().location)
        assertEquals(DEFAULT_MAP_CENTER, session.container.locations.currentLocation())
      }

  @Test
  fun aSecondStartChangesNothing() =
      runTest(dispatcher) {
        val tutorials = tutorials()
        tutorials.start(flow())
        tutorials.start(flow())
        advanceUntilIdle()
        val session = tutorials.session()

        tutorials.start(flow())
        advanceUntilIdle()

        assertSame(session, tutorials.session())
      }

  @Test
  fun itCanBePlayedAgainFromTheStart() =
      runTest(dispatcher) {
        val tutorials = tutorials()
        tutorials.start(flow(done = true))
        advanceUntilIdle()
        assertEquals(1, tutorials.session().runner.uiState.value.stepIndex)
        tutorials.leave()
        assertEquals(TutorialSessionState.Idle, tutorials.state.value)

        tutorials.start(flow())
        advanceUntilIdle()

        assertEquals(0, tutorials.session().runner.uiState.value.stepIndex)
      }

  @Test
  fun leavingIsNotFinishing_andFinishingWaitsForTheLastStep() =
      runTest(dispatcher) {
        val tutorials = tutorials()
        tutorials.start(flow())
        advanceUntilIdle()
        tutorials.finish()
        assertTrue(tutorials.state.value is TutorialSessionState.Playing)
        tutorials.leave()
        advanceUntilIdle()

        assertTrue(progress.done.isEmpty())
      }

  @Test
  fun withoutATutorialThereIsNothingToEnd() =
      runTest(dispatcher) {
        val tutorials = tutorials()
        tutorials.leave()
        tutorials.finish()
        advanceUntilIdle()

        assertEquals(TutorialSessionState.Idle, tutorials.state.value)
        assertTrue(progress.done.isEmpty())
      }

  @Test
  fun aFullDiskDoesNotKeepTheUserInTheTutorial() =
      runTest(dispatcher) {
        progress.failWrites = true
        val tutorials = tutorials()
        tutorials.start(flow(done = true))
        advanceUntilIdle()
        tutorials.finish()
        advanceUntilIdle()

        assertEquals(TutorialSessionState.Idle, tutorials.state.value)
        assertTrue(progress.done.isEmpty())
      }

  @Test
  fun signingOutDropsTheTutorialBeingPlayed() =
      runTest(dispatcher) {
        val signedIn = ViewModelStore()
        val factory =
            TutorialSessionViewModel.factory(
                TestAppContainer(locations = FakeLocationRepository(location = here)),
                "ada",
                context,
            )
        val tutorials = ViewModelProvider(signedIn, factory)[TutorialSessionViewModel::class.java]
        tutorials.start(flow())
        advanceUntilIdle()
        // The factory names the world with the app's own strings
        val cafe = tutorials.session().world.state.value.venues.single()
        assertEquals("ada ${context.getString(android.R.string.ok)}", cafe.name)

        signedIn.clear()

        assertEquals(TutorialSessionState.Idle, tutorials.state.value)
      }

  @Test
  fun aPhotoPickedInATutorialIsReadFromThePhone() =
      runTest(dispatcher) {
        val photo = Uri.parse("content://photos/1")
        shadowOf(context.contentResolver)
            .registerInputStream(photo, ByteArrayInputStream(byteArrayOf(1, 2)))
        val tutorials =
            TutorialSessionViewModel.factory(TestAppContainer(), "ada", context, dispatcher)
                .create(TutorialSessionViewModel::class.java, CreationExtras.Empty)
        tutorials.start(flow())
        advanceUntilIdle()
        val photos = tutorials.session().container.proofPhotos

        val sent = photos.upload("booking", photo).getOrThrow()

        assertArrayEquals(byteArrayOf(1, 2), photos.download(sent).getOrThrow())
      }
}
