// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.DirectChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.chat.ReservationChatRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.location.FusedLocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPoster
import com.github.aroundteam2026.aroundapp.model.notification.NotificationPromptStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.notification.NotificationRegistrationProvider
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.onboarding.OnboardingStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.party.PartyRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.QuestRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.quest.RefusedQuestWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ProofPhotoRepositoryStorage
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueueWorkManager
import com.github.aroundteam2026.aroundapp.model.reservation.RefusedWritesProvider
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.user.PendingRoleStoreSharedPrefs
import com.github.aroundteam2026.aroundapp.model.user.UserPictureRepositoryStorage
import com.github.aroundteam2026.aroundapp.model.user.UserRepositoryProvider
import com.github.aroundteam2026.aroundapp.model.venue.VenueRepositoryProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests that the app's container gives what the `*Provider` objects build, not something else. */
@RunWith(AndroidJUnit4::class)
class FirebaseAppContainerTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val container = FirebaseAppContainer(app)

  @Before
  fun setUp() {
    // Another test in this process may have initialized the default app already
    if (FirebaseApp.getApps(app).isEmpty()) FirebaseApp.initializeApp(app)
    // Robolectric doesn't run the app's startup initializer, which sets WorkManager up
    WorkManagerTestInitHelper.initializeTestWorkManager(app)
  }

  @Test
  fun theFirestoreRepositoriesAreTheProvidersShared() {
    assertSame(AuthRepositoryProvider.repository, container.auth)
    assertSame(UserRepositoryProvider.repository, container.users)
    assertSame(VenueRepositoryProvider.repository, container.venues)
    assertSame(QuestRepositoryProvider.repository, container.quests)
    assertSame(ReservationRepositoryProvider.repository, container.reservations)
    assertSame(PartyRepositoryProvider.repository, container.parties)
    assertSame(CompletionRepositoryProvider.repository, container.completions)
    assertSame(PresenceRepositoryProvider.repository, container.presences)
    assertSame(DirectChatRepositoryProvider.repository, container.directChats)
    assertSame(ReservationChatRepositoryProvider.repository, container.reservationChats)
    assertSame(NotificationTokenRepositoryProvider.repository, container.notificationTokens)
    assertSame(NotificationRegistrationProvider.registration, container.notificationRegistration)
  }

  @Test
  fun thePhonesStoresAreBuiltOnceOnTheApplication() {
    assertTrue(container.notificationShade is NotificationPoster)
    assertTrue(container.notificationPrompts is NotificationPromptStoreSharedPrefs)
    assertTrue(container.onboarding is OnboardingStoreSharedPrefs)
    assertTrue(container.pendingRoles is PendingRoleStoreSharedPrefs)
    listOf<() -> Any>(
            { container.notificationShade },
            { container.notificationPrompts },
            { container.onboarding },
            { container.pendingRoles },
        )
        .forEach { member -> assertSame(member(), member()) }
  }

  @Test
  fun thePhonesOwnRepositoriesAreBuiltOnTheApplication() {
    assertTrue(container.locations is FusedLocationRepository)
    assertTrue(container.proofPhotos is ProofPhotoRepositoryStorage)
    assertTrue(container.proofUploadQueue is ProofUploadQueueWorkManager)
    // Not the same instance, but one of the same kind, as the provider builds one on each call
    assertSame(
        AddressSearchRepositoryProvider.repository(app)::class,
        container.addressSearch::class,
    )
  }

  @Test
  fun theVenuesAndExplorersPicturesAreKeptInTheirOwnFolders() {
    val explorers = container.userPictures as UserPictureRepositoryStorage
    val venues = container.venuePictures as UserPictureRepositoryStorage

    assertEquals(UserPictureRepositoryStorage.USER_PICTURES, explorers.folder)
    assertEquals(UserPictureRepositoryStorage.VENUE_PICTURES, venues.folder)
  }

  @Test
  fun theRefusedWritesAreThoseOfTheUserAsked() {
    assertSame(
        RefusedWritesProvider.refusedWrites(app, "explorer"),
        container.refusedWrites("explorer"),
    )
    assertSame(
        RefusedQuestWritesProvider.refusedWrites(app, "venue"),
        container.refusedQuestWrites("venue"),
    )
  }

  @Test
  fun forgettingAUsersRefusedWritesDropsThem() {
    val explorers = container.refusedWrites("explorer")
    val venues = container.refusedQuestWrites("venue")

    container.forgetRefusedWrites("explorer")
    container.forgetRefusedQuestWrites("venue")

    assertNotSame(explorers, container.refusedWrites("explorer"))
    assertNotSame(venues, container.refusedQuestWrites("venue"))
  }
}
