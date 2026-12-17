// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.aroundteam2026.aroundapp.model.address.AddressSearchResult
import com.github.aroundteam2026.aroundapp.model.common.GeoBounds
import com.github.aroundteam2026.aroundapp.model.common.Location
import com.github.aroundteam2026.aroundapp.model.location.FakeLocationRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationChannelKind
import com.github.aroundteam2026.aroundapp.model.quest.ProofType
import com.github.aroundteam2026.aroundapp.model.reservation.CompletionStatus
import com.github.aroundteam2026.aroundapp.model.reservation.Proof
import com.github.aroundteam2026.aroundapp.model.user.PendingRole
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tests [SandboxAppContainer] and the small parts it is made of. */
@RunWith(AndroidJUnit4::class)
class SandboxAppContainerTest {
  private val here = Location(46.5220, 6.6330)
  private val booked = approvedBooking(ProofType.PHOTO) { NOW }
  private val world = booked.first
  private val id = booked.second
  private val container =
      SandboxAppContainer(
          world = world,
          uid = "ada",
          realLocations = FakeLocationRepository(location = null),
          defaultLocation = here,
          readPhoto = { byteArrayOf(1, 2) },
      )

  @Test
  fun theUserIsSignedInFromTheStartAndAgainAfterSigningOut() = runTest {
    val auth = container.auth
    assertEquals("ada", auth.currentUserId.value)

    val signIns =
        listOf(
            suspend { auth.signInWithEmail("a@b.ch", "password") },
            suspend { auth.signUpWithEmail("a@b.ch", "password") },
            suspend { auth.signInWithGoogle("token") },
            suspend { auth.signUpWithGoogle("token") },
        )
    for (signIn in signIns) {
      auth.signOut()
      assertNull(auth.currentUserId.value)
      assertEquals("ada", signIn().getOrThrow())
      assertEquals("ada", auth.currentUserId.value)
    }
  }

  @Test
  fun everyRepositoryReadsTheSameWorld() = runTest {
    val location = container.proofPhotos.upload(id, Uri.EMPTY).getOrThrow()
    container.completions.submit(id, "venue", "ada", Proof.Photo(location)).getOrThrow()
    world.approveProof(id).getOrThrow()

    val seen = container.completions.observeForVenue("venue").first().single()
    assertEquals(CompletionStatus.APPROVED, seen.status)
    assertTrue(world.proofPhotos.read(location).isSuccess)
    assertTrue(container.proofUploadQueue.waiting.first().isEmpty())
    val state = world.state.value
    assertEquals(state.quests.single(), container.quests.getQuest("quest"))
    assertEquals(state.reservations, container.reservations.observeForExplorer("bob").first())
    assertEquals(state.members, container.parties.observeMembers(id).first())
  }

  @Test
  fun usersAndVenuesPicturesAreKeptApart() = runTest {
    val users = container.userPictures.upload("ada", Uri.EMPTY).getOrThrow()
    val venues = container.venuePictures.upload("ada", Uri.EMPTY).getOrThrow()

    assertNotEquals(users, venues)
    assertArrayEquals(byteArrayOf(1, 2), container.userPictures.download(users).getOrThrow())
    assertTrue(container.userPictures.download(venues).isFailure)
  }

  @Test
  fun notificationsDoNothingAndAreNeverAskedFor() = runTest {
    container.startNotificationRegistration()
    container.notificationShade.dismiss(id, NotificationChannelKind.entries.first())

    assertTrue(container.notificationRegistration.register().isSuccess)
    val token = container.notificationRegistration.id().getOrThrow()
    assertTrue(container.notificationTokens.save("ada", token).isSuccess)
    assertTrue(container.notificationTokens.delete("ada", token).isSuccess)
    container.notificationPrompts.markAnswered()
    assertTrue(container.notificationPrompts.wasAnswered())
  }

  @Test
  fun theFirstRunPagesCountAsSeen() = runTest {
    assertTrue(container.onboarding.wasSeen("ada"))
    container.onboarding.markSeen("ada")
    container.onboarding.markDone("ada", "flow", version = 1)
    assertNull(container.onboarding.doneVersion("ada", "flow"))
  }

  @Test
  fun aPendingRoleIsKeptUntilCleared() = runTest {
    val pending = PendingRole(Role.VENUE, uid = null)
    assertNull(container.pendingRoles.load())

    container.pendingRoles.save(pending)
    assertEquals(pending, container.pendingRoles.load())

    container.pendingRoles.clear()
    assertNull(container.pendingRoles.load())
  }

  @Test
  fun thePhoneIsOnlineAtTheDefaultLocationAndFindsNoAddress() = runTest {
    assertTrue(container.connectivity.isOnline.first())
    assertEquals(here, container.locations.currentLocation())
    assertEquals(
        AddressSearchResult.Found(emptyList()),
        container.addressSearch.search("Rue", near = null),
    )
  }

  @Test
  fun beingVisibleShowsTheUserUntilTheyHideOrItEnds() = runTest {
    val around = GeoBounds(south = 46.0, west = 6.0, north = 47.0, east = 7.0)
    container.presences.show("ada", here, availableUntil = NOW + 10)

    assertEquals(here, container.presences.observeOwn("ada").first()?.location)
    assertEquals(1, container.presences.observeNearby(around, NOW).first().size)
    assertTrue(container.presences.observeNearby(around, NOW + 10).first().isEmpty())

    container.presences.hide("ada")
    assertNull(container.presences.observeOwn("ada").first())
  }

  @Test
  fun refusedWritesLastUntilTheyAreForgotten() {
    val explorers = container.refusedWrites("ada")
    val venues = container.refusedQuestWrites("venue")
    assertSame(explorers, container.refusedWrites("ada"))
    assertSame(venues, container.refusedQuestWrites("venue"))

    container.forgetRefusedWrites("ada")
    container.forgetRefusedQuestWrites("venue")

    assertNotSame(explorers, container.refusedWrites("ada"))
    assertNotSame(venues, container.refusedQuestWrites("venue"))
  }

  @Test
  fun chatsAreSentAsTheSignedInUser() = runTest {
    val direct = container.directChats.startChat("ada", "someone").getOrThrow()
    assertTrue(container.directChats.send(direct, "ada", "Hi").isSuccess)
    container.reservationChats.send(id, "Hi")
    val sent = container.reservationChats.observeMessages(id).first().single()
    assertEquals("ada", sent.senderUid)
  }

  private companion object {
    const val NOW = 1_000L
  }
}
