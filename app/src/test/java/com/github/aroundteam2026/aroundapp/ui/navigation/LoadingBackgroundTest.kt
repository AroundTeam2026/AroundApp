// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.venue.FakeVenueRepository
import com.github.aroundteam2026.aroundapp.model.venue.Venue
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepository
import com.github.aroundteam2026.aroundapp.resources.C
import com.github.aroundteam2026.aroundapp.ui.WithAppContainer
import com.github.aroundteam2026.aroundapp.ui.assertCornerIs
import com.github.aroundteam2026.aroundapp.ui.theme.AroundAppTheme
import com.github.aroundteam2026.aroundapp.ui.theme.AroundColors
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The screens shown while the session, the role or the venue is read paint the app's background,
 * not the window's: bare, they flashed white between "Create account" and "Set up your profile"
 * (#1043). The corner of each, away from its spinner, must be the theme's background.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoadingBackgroundTest {
  @get:Rule val compose = createComposeRule()

  private fun show(darkTheme: Boolean, content: @Composable () -> Unit) = compose.setContent {
    AroundAppTheme(darkTheme) { WithAppContainer { content() } }
  }

  @Composable
  private fun appRootLoading() {
    AppRoot(
        destination = AppDestination.LOADING,
        authFlow = {},
        roleSelection = {},
        explorerHome = {},
        venueEntry = {},
        profileError = {},
    )
  }

  /** A venue that is never read, so the entry stays on its loading screen. */
  private val unreadVenues =
      object : VenueRepository by FakeVenueRepository() {
        override suspend fun getVenue(venueId: String): Venue? = awaitCancellation()
      }

  @Composable
  private fun venueEntryLoading() {
    VenueEntry(
        userId = "venue",
        onSignOut = {},
        homeGate = NO_HOME_GATE,
        viewModel = remember { VenueEntryViewModel("venue", unreadVenues) },
    )
  }

  @Test
  fun theAppsLoadingScreenIsCreamInLightMode() {
    show(darkTheme = false) { appRootLoading() }

    compose.assertCornerIs(C.Tag.APP_LOADING, AroundColors.Cream)
  }

  @Test
  fun theAppsLoadingScreenIsInkInDarkMode() {
    show(darkTheme = true) { appRootLoading() }

    compose.assertCornerIs(C.Tag.APP_LOADING, AroundColors.Ink)
  }

  @Test
  fun theVenuesLoadingScreenIsCreamInLightMode() {
    show(darkTheme = false) { venueEntryLoading() }

    compose.assertCornerIs(C.Tag.VENUE_ENTRY_LOADING, AroundColors.Cream)
  }

  @Test
  fun theVenuesLoadingScreenIsInkInDarkMode() {
    show(darkTheme = true) { venueEntryLoading() }

    compose.assertCornerIs(C.Tag.VENUE_ENTRY_LOADING, AroundColors.Ink)
  }
}
