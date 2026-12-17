// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.aroundteam2026.aroundapp.R
import com.github.aroundteam2026.aroundapp.model.AppContainer
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.github.aroundteam2026.aroundapp.model.user.User
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.UserRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.completion.FakeActivityResults
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import com.github.aroundteam2026.aroundapp.ui.theme.DarkColorScheme
import com.github.aroundteam2026.aroundapp.ui.theme.LANDSCAPE_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.LARGE_FONT
import com.github.aroundteam2026.aroundapp.ui.theme.NARROW_PHONE
import com.github.aroundteam2026.aroundapp.ui.theme.assertButtonFitsAndCentresItsLabel
import com.github.aroundteam2026.aroundapp.ui.theme.assertTakesHeight
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ProfileSetupScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val connectivity = FakeConnectivityRepository()
  private val users = FakeUserRepository()

  /**
   * The gate of "explorer" over [home], on a container of fakes whose profiles are [profiles] and
   * pictures [photos].
   */
  @Composable
  private fun Gate(
      profiles: UserRepository,
      photos: UserPictureRepository,
      onSignOut: () -> Unit,
      home: @Composable (ProfileSetupViewModel) -> Unit,
  ) {
    val container = remember {
      object : AppContainer by TestAppContainer(connectivity = connectivity) {
        override val users = profiles
        override val userPictures = photos
      }
    }
    WithAppContainer(container) { ExplorerProfileSetupGate("explorer", onSignOut, home) }
  }

  // The label is a separate Text, so TalkBack only reads it if the field carries it as its name
  @Test
  fun theNameFieldIsNamedAfterItsLabel() {
    runBlocking { users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow() }
    compose.setContent {
      AroundAppTheme {
        Gate(
            users,
            FakeUserPictureRepository(),
            onSignOut = {},
        ) {}
      }
    }

    compose
        .onNode(
            hasContentDescription(compose.activity.getString(R.string.profile_setup_name)) and
                hasSetTextAction()
        )
        .assertIsDisplayed()
        .assert(hasTestTag(C.Tag.PROFILE_SETUP_NAME))
  }

  @Test
  fun firstTimeExplorerSeesSetupThenHomeOnlyAfterSaving() {
    runBlocking { users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow() }
    compose.setContent {
      AroundAppTheme {
        Gate(
            users,
            FakeUserPictureRepository(),
            onSignOut = {},
        ) {
          Text("Explorer home", modifier = Modifier.testTag(C.Tag.APP))
        }
      }
    }
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_ERROR).assertTextEquals("Enter a display name.")
    compose.onNodeWithTag(C.Tag.APP).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performTextInput("Ada")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()
    compose.onNodeWithTag(C.Tag.APP).assertIsDisplayed()
  }

  @Test
  fun failedSaveUnlocksTheFormAndShowsAnError() {
    runBlocking { users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow() }
    val result = CompletableDeferred<Result<Unit>>()
    val refusing =
        object : UserRepository by users {
          override suspend fun updateProfile(
              uid: String,
              displayName: String,
              pictureUrl: String?,
          ) = result.await()
        }
    compose.setContent {
      AroundAppTheme {
        Gate(
            refusing,
            FakeUserPictureRepository(),
            onSignOut = {},
        ) {
          Text("Explorer home", modifier = Modifier.testTag(C.Tag.APP))
        }
      }
    }
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performTextInput("Ada")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).assertIsNotEnabled()
    result.complete(Result.failure(IllegalStateException("offline")))
    compose
        .onNodeWithTag(C.Tag.PROFILE_SETUP_ERROR)
        .assertTextEquals("Could not save your profile. Please try again.")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).assertIsEnabled()
    compose.onNodeWithTag(C.Tag.APP).assertDoesNotExist()
  }

  @Test
  fun loadErrorExplainsItselfAndOffersRetryAndSignOut() {
    runBlocking { users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow() }
    var reads = 0
    val flaky =
        object : UserRepository by users {
          override fun observeUser(uid: String): Flow<User?> =
              if (reads++ == 0) flow { throw IllegalStateException("offline") }
              else users.observeUser(uid)
        }
    var signOuts = 0
    compose.setContent {
      AroundAppTheme {
        Gate(
            flaky,
            FakeUserPictureRepository(),
            onSignOut = { signOuts++ },
        ) {}
      }
    }
    compose.onNodeWithTag(C.Tag.ROLE_PROFILE_ERROR).assertIsDisplayed()
    compose.onNodeWithText("Could not load your profile.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.RETRY_OR_SIGN_OUT_SIGN_OUT).performClick()
    assertEquals(1, signOuts)

    compose.onNodeWithTag(C.Tag.RETRY_OR_SIGN_OUT_RETRY).performClick()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).assertIsDisplayed()
  }

  @Test
  fun theBackArrowSignsOutToSignIn() {
    newExplorer()
    var signOuts = 0
    showSetup(onSignOut = { signOuts++ })

    compose
        .onNodeWithTag(C.Tag.PROFILE_FORM_BACK)
        .assert(hasContentDescription("Back to sign-in"))
        .performClick()

    assertEquals(1, signOuts)
  }

  @Test
  fun systemBackSignsOutToSignIn() {
    newExplorer()
    var signOuts = 0
    showSetup(onSignOut = { signOuts++ })
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).assertIsDisplayed()

    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    assertEquals(1, signOuts)
  }

  // Leaving mid-save would sign out under a profile write; system back must not close the app
  // either
  @Test
  fun whileSavingNeitherWayBackSignsOutNorClosesTheApp() {
    newExplorer()
    val pending =
        object : UserRepository by users {
          override suspend fun updateProfile(
              uid: String,
              displayName: String,
              pictureUrl: String?,
          ): Result<Unit> = awaitCancellation()
        }
    var signOuts = 0
    showSetup(repository = pending, onSignOut = { signOuts++ })
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performTextInput("Ada")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()

    compose.onNodeWithTag(C.Tag.PROFILE_FORM_BACK).assertIsNotEnabled()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()

    assertEquals(0, signOuts)
    assertFalse(compose.activity.isFinishing)
  }

  private fun showSetup(
      repository: UserRepository = users,
      pictures: FakeUserPictureRepository = FakeUserPictureRepository(),
      results: FakeActivityResults = FakeActivityResults(),
      onSignOut: () -> Unit = {},
  ) {
    compose.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides results) {
        AroundAppTheme {
          Gate(
              repository,
              pictures,
              onSignOut = onSignOut,
          ) {
            Text("Explorer home", modifier = Modifier.testTag(C.Tag.APP))
          }
        }
      }
    }
  }

  /** Waits until a picked photo is ready, as "Continue" is off while it is being prepared. */
  private fun waitUntilContinueEnabled() {
    compose.waitUntil(5_000) {
      runCatching { compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).assertIsEnabled() }
          .isSuccess
    }
  }

  private fun newExplorer() = runBlocking {
    users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow()
  }

  /** A picture file the gallery hands back, filled with [color]. */
  private fun galleryPhoto(color: Int): Uri {
    val file = File.createTempFile("gallery", ".jpg", compose.activity.cacheDir)
    val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
    return Uri.fromFile(file)
  }

  /** The shrunk copies the profile keeps in the cache's "proofs" folder until they're discarded. */
  private fun preparedCopies(): List<File> =
      File(compose.activity.cacheDir, "proofs").listFiles()?.toList().orEmpty()

  /** Whether the avatar's centre is mostly red, as the test photo is, rather than the fallback. */
  private fun SemanticsNodeInteraction.showsRed(): Boolean {
    val image = captureToImage()
    val centre = image.toPixelMap()[image.width / 2, image.height / 2].toArgb()
    return android.graphics.Color.red(centre) > 200 && android.graphics.Color.green(centre) < 60
  }

  /** A profile that is never read, so the setup stays on its spinner. */
  private fun showLoading() {
    showSetup(
        object : UserRepository by users {
          override fun observeUser(uid: String): Flow<User?> = flow { awaitCancellation() }
        }
    )
  }

  /** Bare, the spinner's screen showed the window's white between "Create account" and the form. */
  @Test
  fun theSpinnerScreenIsCreamInLightMode() {
    showLoading()

    assertEquals(
        AroundColors.Cream.toArgb(),
        compose.onNodeWithTag(C.Tag.PROFILE_SETUP_LOADING).captureToImage().cornerColor(),
    )
  }

  @Test
  @Config(qualifiers = "night")
  fun theSpinnerScreenIsInkInDarkMode() {
    showLoading()

    assertEquals(
        AroundColors.Ink.toArgb(),
        compose.onNodeWithTag(C.Tag.PROFILE_SETUP_LOADING).captureToImage().cornerColor(),
    )
  }

  private fun ImageBitmap.cornerColor() = toPixelMap()[0, 0].toArgb()

  @Test
  fun spinnerShowsUntilTheProfileArrives() {
    val pending =
        object : UserRepository by users {
          override fun observeUser(uid: String): Flow<User?> = flow { awaitCancellation() }
        }
    showSetup(pending)
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_LOADING).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).assertDoesNotExist()
  }

  @Test
  fun overlongNameShowsTheLimit() {
    newExplorer()
    showSetup()
    compose
        .onNodeWithTag(C.Tag.PROFILE_SETUP_NAME)
        .performTextInput("x".repeat(ProfileSetupViewModel.MAX_NAME_LENGTH + 1))
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()
    compose
        .onNodeWithTag(C.Tag.PROFILE_SETUP_ERROR)
        .assertTextEquals("Use ${ProfileSetupViewModel.MAX_NAME_LENGTH} characters or fewer.")
    compose.onNodeWithTag(C.Tag.APP).assertDoesNotExist()
  }

  @Test
  fun nameLimitMessageTakesItsNumberFromItsArgument() {
    // Fails if the limit is written into the string again instead of passed from the constant
    val resources = compose.activity.resources
    val message = R.plurals.profile_setup_name_too_long
    assertEquals(
        "Use $SINGULAR_LIMIT character or fewer.",
        resources.getQuantityString(message, SINGULAR_LIMIT, SINGULAR_LIMIT),
    )
    assertEquals(
        "Use $PLURAL_LIMIT characters or fewer.",
        resources.getQuantityString(message, PLURAL_LIMIT, PLURAL_LIMIT),
    )
  }

  @Test
  fun pickedPhotoIsPreviewedReplacedAndUploadedWithTheName() {
    newExplorer()
    val pictures = FakeUserPictureRepository()
    showSetup(
        pictures = pictures,
        results = FakeActivityResults(gallery = galleryPhoto(android.graphics.Color.RED)),
    )
    val avatar = compose.onNodeWithTag(C.Tag.PICTURE_AVATAR)
    // The shrinking runs off the main thread, so wait for its preview
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) { avatar.showsRed() && preparedCopies().size == 1 }
    val first = preparedCopies().single()
    // A second pick makes a new copy and discards the first, so only the new one is left
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) { preparedCopies().let { it.size == 1 && it.single() != first } }
    compose.waitUntil(5_000) { avatar.showsRed() }

    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performTextInput("Ada")
    waitUntilContinueEnabled()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()
    compose.waitUntil(5_000) { runBlocking { users.getUser("explorer")?.pictureUrl } != null }
    val saved = runBlocking { users.getUser("explorer") }
    assertEquals("Ada", saved?.displayName)
    assertTrue(saved?.pictureUrl.orEmpty().contains("user-pictures/explorer/"))
    compose.onNodeWithTag(C.Tag.APP).assertIsDisplayed()
  }

  // #999: at setup, a picked photo could only be replaced, never removed
  @Test
  fun aPickedPhotoCanBeRemovedAtSetupAndIsNotUploaded() {
    newExplorer()
    showSetup(
        // Any upload would fail the save, so saving shows that nothing was uploaded
        pictures = FakeUserPictureRepository().apply { failure = IOException("Not expected") },
        results = FakeActivityResults(gallery = galleryPhoto(android.graphics.Color.RED)),
    )
    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) { compose.onNodeWithTag(C.Tag.PICTURE_AVATAR).showsRed() }
    compose
        .onNodeWithTag(C.Tag.PICTURE_PICK)
        .assertTextEquals(compose.activity.getString(R.string.profile_edit_change_photo))
    val hint = compose.activity.getString(R.string.profile_setup_photo_optional)
    compose.onNodeWithText(hint).assertDoesNotExist()

    compose
        .onNodeWithTag(C.Tag.PICTURE_REMOVE)
        .assertTextEquals(compose.activity.getString(R.string.profile_edit_remove_photo))
        .performClick()
    compose.onNodeWithTag(C.Tag.PICTURE_REMOVE).assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.PICTURE_PICK)
        .assertTextEquals(compose.activity.getString(R.string.profile_setup_add_photo))
    compose.onNodeWithText(hint).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performTextInput("Ada")
    waitUntilContinueEnabled()
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performClick()

    compose.waitUntil(5_000) { runBlocking { users.getUser("explorer")?.displayName } == "Ada" }
    assertNull(runBlocking { users.getUser("explorer") }?.pictureUrl)
  }

  @Test
  fun theAddPhotoButtonTakesItsFigmaHeight() {
    newExplorer()
    showSetup()

    // Not padded to Material's 48 dp touch target, which would move the fields below it
    compose.assertTakesHeight(C.Tag.PICTURE_PICK, PHOTO_BUTTON_HEIGHT)
  }

  @Test
  @Config(qualifiers = NARROW_PHONE, fontScale = LARGE_FONT)
  fun onANarrowPhoneWithALargeFontTheAddPhotoButtonFitsAndCentresItsWrappedLabel() {
    newExplorer()
    showSetup()

    // The button's Figma height
    compose.assertButtonFitsAndCentresItsLabel(
        C.Tag.PICTURE_PICK,
        compose.activity.getString(R.string.profile_setup_add_photo),
        minHeight = PHOTO_BUTTON_HEIGHT,
    )
  }

  @Test
  fun unreadablePhotoShowsAnErrorAndKeepsTheForm() {
    newExplorer()
    val notAnImage =
        File.createTempFile("gallery", ".jpg", compose.activity.cacheDir).apply {
          writeText("not an image")
        }
    showSetup(results = FakeActivityResults(gallery = Uri.fromFile(notAnImage)))
    compose.onNodeWithTag(C.Tag.PICTURE_PICK).performClick()
    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.PROFILE_SETUP_ERROR).fetchSemanticsNodes().isNotEmpty()
    }
    compose
        .onNodeWithTag(C.Tag.PROFILE_SETUP_ERROR)
        .assertTextEquals("Could not prepare that photo. Try another.")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).assertIsEnabled()
  }

  // In landscape the form is taller than the screen, so it must scroll to "Continue" (#898)
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscapeTheFormScrollsToTheNameAndContinue() {
    newExplorer()
    showSetup()

    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_NAME).performScrollTo().performTextInput("Ada")
    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performScrollTo().performClick()

    compose.onNodeWithTag(C.Tag.APP).assertIsDisplayed()
    assertEquals("Ada", runBlocking { users.getUser("explorer")?.displayName })
  }

  // The keyboard leaves the form less room, so "Continue" scrolls up above it (#898)
  @Test
  fun withTheKeyboardOpenContinueScrollsAboveIt() {
    newExplorer()
    showSetup()
    openKeyboardOverTheForm()

    compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).performScrollTo()

    val screen = compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).getUnclippedBoundsInRoot()
    val button = compose.onNodeWithTag(C.Tag.PROFILE_SETUP_CONTINUE).getUnclippedBoundsInRoot()
    assertTrue(
        "Continue ends at ${button.bottom}",
        button.bottom <= screen.bottom - KEYBOARD_HEIGHT.dp,
    )
  }

  /**
   * Gives the window a keyboard [KEYBOARD_HEIGHT] pixels tall, as Android does for a focused field.
   */
  private fun openKeyboardOverTheForm() {
    val keyboard =
        WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD_HEIGHT))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
    compose.runOnUiThread {
      val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
      ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), keyboard)
    }
    compose.waitForIdle()
  }

  @Test
  fun firstTimeSetupUsesTheDarkThemeBackground() {
    runBlocking { users.createUser(User("explorer", "", Role.EXPLORER, 1L)).getOrThrow() }
    compose.setContent {
      AroundAppTheme(darkTheme = true) {
        Gate(
            users,
            FakeUserPictureRepository(),
            onSignOut = {},
        ) {}
      }
    }
    val screen = compose.onNodeWithTag(C.Tag.PROFILE_SETUP_SCREEN).captureToImage()
    assertEquals(DarkColorScheme.background, screen.toPixelMap()[0, 0])
  }

  private companion object {
    /** The keyboard's height, in pixels; dp too, at the tests' mdpi density. */
    const val KEYBOARD_HEIGHT = 300

    /** A name limit that picks the plural's "one" form. */
    const val SINGULAR_LIMIT = 1

    /** A name limit that picks the plural's "other" form, and differs from the real one. */
    const val PLURAL_LIMIT = 30
  }
}
