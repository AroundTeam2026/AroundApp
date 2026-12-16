// Co-authored-by: OpenAI Codex
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.venue

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueLimits
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.completion.FakeActivityResults
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.DarkColorScheme
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w413dp-h917dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VenueInitializationScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val repository = ScreenVenueRepository()
  private val pictures = FakeUserPictureRepository()
  private var editing = false
  private val viewModel by lazy {
    VenueInitializationViewModel(
        FakeAuthRepository("owner-1"),
        repository,
        pictures,
        editing = editing,
    )
  }
  private val navigatedIds = mutableListOf<String>()
  private var backCalls = 0
  private val recompositions = mutableIntStateOf(0)

  private fun launch(
      darkTheme: Boolean = false,
      results: FakeActivityResults = FakeActivityResults(),
  ) {
    compose.setContent {
      recompositions.intValue
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides results) {
        AroundAppTheme(darkTheme = darkTheme) {
          VenueInitializationScreen(
              viewModel,
              onBack = { backCalls++ },
              onContinueToLocation = { navigatedIds.add(it) },
          )
        }
      }
    }
  }

  /** A picture file the gallery hands back. */
  private fun galleryPicture(): Uri {
    val file = File.createTempFile("gallery", ".jpg", compose.activity.cacheDir)
    val bitmap =
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
          eraseColor(android.graphics.Color.RED)
        }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
    return Uri.fromFile(file)
  }

  @Test
  fun setupUploadsAPickedPictureWithTheVenue() {
    launch(results = FakeActivityResults(gallery = galleryPicture()))
    compose.onNodeWithText("Optional, you can add one later").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertTextEquals("Add a picture").performClick()
    // The picture is shrunk off the main thread before the form takes it
    compose.waitUntil(5_000) { viewModel.uiState.value.photo != null }
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("Café")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()

    compose.waitUntil(5_000) { navigatedIds.isNotEmpty() }
    val saved = runBlocking { repository.getVenue("owner-1") }
    assertTrue(saved?.pictureUrl.orEmpty().contains("/owner-1/"))
  }

  // #999: at setup, a picked picture could only be replaced, never removed
  @Test
  fun setupOffersToChangeOrRemoveAPickedPicture() {
    launch(results = FakeActivityResults(gallery = galleryPicture()))
    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) { viewModel.uiState.value.photo != null }
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertTextEquals("Change picture")
    compose.onNodeWithText("Optional, you can add one later").assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertTextEquals("Remove picture").performClick()
    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertTextEquals("Add a picture")
    compose.onNodeWithText("Optional, you can add one later").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("Café")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()

    compose.waitUntil(5_000) { navigatedIds.isNotEmpty() }
    val saved = runBlocking { repository.getVenue("owner-1") }
    assertEquals("Café", saved?.name)
    assertNull(saved?.pictureUrl)
  }

  @Test
  fun editingOffersToChangeOrRemoveTheSavedPicture() {
    runBlocking {
      repository.seed(Venue("owner-1", "Café", null, 50, null, 1L, pictureUrl = "gs://b/p"))
    }
    editing = true
    launch()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertTextEquals("Change picture")
    compose.onNodeWithText("Optional, you can add one later").assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertTextEquals("Remove picture").performClick()
    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose.waitForIdle()
    assertNull(runBlocking { repository.getVenue("owner-1") }?.pictureUrl)
  }

  @Test
  fun anUnreadablePictureSaysSoAndKeepsTheForm() {
    val notAnImage =
        File.createTempFile("gallery", ".jpg", compose.activity.cacheDir).apply {
          writeText("not an image")
        }
    launch(results = FakeActivityResults(gallery = Uri.fromFile(notAnImage)))
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.VENUE_INITIALIZATION_ERROR).fetchSemanticsNodes().isNotEmpty()
    }
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR)
        .assertTextEquals("Could not prepare that picture. Try another.")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).assertIsEnabled()
  }

  @Test
  fun venueSetupInheritsParentDarkTheme() {
    launch(darkTheme = true)
    val image = compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_SCREEN).captureToImage()
    assertEquals(DarkColorScheme.background, image.toPixelMap()[0, 0])
  }

  @Test
  fun focusedNameFieldUsesTheLightAccent() =
      assertFocusedBorder(darkTheme = false, AroundColors.Purple)

  @Test
  fun focusedNameFieldUsesTheDarkAccent() =
      assertFocusedBorder(darkTheme = true, AroundColors.Cream)

  private fun assertFocusedBorder(darkTheme: Boolean, expected: Color) {
    launch(darkTheme)
    val field = compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME)
    field.performClick()
    compose.waitForIdle()
    val image = field.captureToImage()
    // Inside the left border, halfway down
    assertEquals(expected, image.toPixelMap()[1, image.height / 2])
  }

  @Test
  fun editingShowsItsOwnTitle() {
    compose.setContent {
      AroundAppTheme {
        VenueInitializationContent(
            VenueInitializationUiState(businessName = "Café", hasVenue = true, editing = true),
            onNameChange = {},
            onSubmit = {},
            onBack = {},
        )
      }
    }

    compose.onNodeWithText("Edit your venue").assertIsDisplayed()
    compose.onNodeWithText("Set up your venue").assertDoesNotExist()
    compose.onNodeWithText("Save and continue").assertIsDisplayed()
  }

  @Test
  fun emptyNameShowsValidationWithoutSaving() {
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR)
        .assertTextContains("Enter your business name.")
    assertEquals(0, repository.saveCalls)
    assertTrue(navigatedIds.isEmpty())
  }

  @Test
  fun whitespaceNameShowsValidationAndEditingClearsIt() {
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("   ")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("Cafe")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR).assertDoesNotExist()
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun validSubmissionSavesAndContinuesOnceAcrossRecomposition() {
    launch()
    // A review artifact, generated from the real screen rather than the Figma screenshot.
    val screenshot = compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_SCREEN).captureToImage()
    val output = File("build/reports/venue-initialization.png")
    output.parentFile?.mkdirs()
    output.outputStream().use {
      screenshot.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }

    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("  Café Lumière  ")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
    assertEquals(1, repository.saveCalls)
    val saved = runBlocking { repository.getVenue("owner-1") }!!
    assertEquals("Café Lumière", saved.name)
    assertNull(saved.location)
    assertNull(saved.address)
    assertEquals(VenueLimits.DEFAULT_RADIUS_METERS, saved.radiusMeters)
    compose.runOnIdle { recompositions.intValue++ }
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
  }

  @Test
  fun savingDisablesContinueAndNameUntilCompleted() {
    repository.gate = CompletableDeferred()
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("Cafe")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE)
        .assertIsNotEnabled()
        .assertTextContains("Saving", substring = true)
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_BACK).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertIsNotEnabled()
    assertTrue(navigatedIds.isEmpty())
    compose.runOnIdle { repository.gate!!.complete(Unit) }
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
  }

  @Test
  fun failedSaveShowsErrorAndPreservesNameForRetry() {
    repository.failSave = true
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("My Cafe")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR)
        .assertTextContains("Could not save your venue.", substring = true)
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).assertTextContains("My Cafe")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).assertIsEnabled()
    assertTrue(navigatedIds.isEmpty())
    compose.runOnIdle { repository.failSave = false }
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
  }

  @Test
  fun existingVenuePrefillsDisabledNameAndContinuesWithoutReplacingProfile() {
    val original = Venue("owner-1", "Original", null, 75, "Address", 1L)
    runBlocking { repository.seed(original) }
    launch()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME)
        .assertTextContains("Original")
        .assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
    assertEquals(0, repository.saveCalls)
    assertEquals(original, runBlocking { repository.getVenue("owner-1") })
  }

  @Test
  fun backButtonCallsNavigationOwnerWithoutSaving() {
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_BACK).performClick()
    assertEquals(1, backCalls)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  @Config(qualifiers = "w320dp-h480dp-mdpi")
  fun keyboardDoneSubmitsOnSmallScreen() {
    launch()
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performTextInput("Small Cafe")
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME).performImeAction()
    compose.waitForIdle()
    assertEquals(listOf("owner-1"), navigatedIds)
    assertEquals(1, repository.saveCalls)
  }

  @Test
  fun overlongNameShowsLimitAndDoesNotSave() {
    launch()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_NAME)
        .performTextInput("a".repeat(VenueLimits.MAX_NAME_LENGTH + 1))
    compose.onNodeWithTag(C.Tag.VENUE_INITIALIZATION_CONTINUE).performClick()
    compose
        .onNodeWithTag(C.Tag.VENUE_INITIALIZATION_ERROR)
        .assertTextContains(
            "Use ${VenueLimits.MAX_NAME_LENGTH} characters or fewer",
            substring = true,
        )
    assertEquals(0, repository.saveCalls)
    assertTrue(navigatedIds.isEmpty())
  }

  private class ScreenVenueRepository : VenueRepository {
    private val delegate = FakeVenueRepository()
    var saveCalls = 0
    var gate: CompletableDeferred<Unit>? = null
    var failSave = false

    override fun observeVenue(venueId: String) = delegate.observeVenue(venueId)

    override suspend fun setArea(
        venueId: String,
        location: Location,
        radiusMeters: Int,
        address: String?,
    ) = delegate.setArea(venueId, location, radiusMeters, address)

    override suspend fun setName(venueId: String, name: String) = delegate.setName(venueId, name)

    override suspend fun setPicture(venueId: String, pictureUrl: String?) =
        delegate.setPicture(venueId, pictureUrl)

    override suspend fun getVenue(venueId: String) = delegate.getVenue(venueId)

    override suspend fun createVenue(venue: Venue): Result<Unit> {
      saveCalls++
      gate?.await()
      if (failSave) return Result.failure(IllegalStateException("Offline"))
      return delegate.createVenue(venue)
    }

    suspend fun seed(venue: Venue) {
      delegate.createVenue(venue).getOrThrow()
    }
  }
}
