// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.TEST_LOCATION
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationRegistration
import com.github.aroundteam2026.aroundapp.model.notification.FakeNotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.notification.NotificationTokenRepository
import com.github.aroundteam2026.aroundapp.model.presence.FakePresenceRepository
import com.github.aroundteam2026.aroundapp.model.presence.PresenceRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ProofUploadQueue
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.PHOTO
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.RESERVATION_ID
import com.github.aroundteam2026.aroundapp.model.reservation.ReservationFixtures.VENUE_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
  private val repository = FakeAuthRepository(EXPLORER_UID)
  private val queue = FakeProofUploadQueue()
  private val tokens = FakeNotificationTokenRepository()
  private val registration = FakeNotificationRegistration()
  private val presence = FakePresenceRepository()
  private val store = ViewModelStore()

  @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @After
  fun tearDown() {
    store.clear()
    Dispatchers.resetMain()
  }

  private fun viewModel(
      queue: ProofUploadQueue? = this.queue,
      tokens: NotificationTokenRepository = this.tokens,
      presence: PresenceRepository = this.presence,
  ): ProfileViewModel =
      ViewModelProvider(
          store,
          viewModelFactory {
            initializer { ProfileViewModel(repository, queue, tokens, registration, presence) }
          },
      )[ProfileViewModel::class.java]

  /** The [ProfileViewModel] the app's factory builds on [container]. */
  private fun fromFactory(container: TestAppContainer, cancelsProofUploads: Boolean) =
      ViewModelProvider(store, ProfileViewModel.factory(container, cancelsProofUploads))[
          ProfileViewModel::class.java]

  @Test
  fun theFactoryForAnExplorerCancelsTheContainersQueueAtSignOut() = runTest {
    val container = TestAppContainer(auth = repository, proofUploadQueue = queue)

    fromFactory(container, cancelsProofUploads = true).signOut()

    assertEquals(1, queue.cancelAllCount)
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun theFactoryForAVenueLeavesTheQueueAlone() = runTest {
    val container = TestAppContainer(auth = repository, proofUploadQueue = queue)

    fromFactory(container, cancelsProofUploads = false).signOut()

    assertEquals(0, queue.cancelAllCount)
    assertNull(repository.currentUserId.value)
  }

  /** Shows the explorer to other explorers until far in the future, as the Meet card does. */
  private suspend fun showExplorer() {
    presence.show(EXPLORER_UID, TEST_LOCATION, Long.MAX_VALUE).getOrThrow()
  }

  /** A presence whose hide never answers, as Firestore's while offline. */
  private val offlinePresence =
      object : PresenceRepository by presence {
        override suspend fun hide(uid: String): Result<Unit> = awaitCancellation()
      }

  /** A token repository whose delete never answers, as Firestore's while offline. */
  private val offlineTokens =
      object : NotificationTokenRepository by tokens {
        override suspend fun delete(uid: String, token: String): Result<Unit> = awaitCancellation()
      }

  /** Saves this phone's ID for the explorer, as the registrar does at sign-in. */
  private suspend fun savePhoneToken() {
    tokens.save(EXPLORER_UID, registration.phoneId).getOrThrow()
  }

  @Test
  fun signOutClearsTheSharedSession() {
    viewModel().signOut()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_cancelsEveryQueuedProofWhileStillSignedIn() = runTest {
    queue.enqueue(RESERVATION_ID, VENUE_ID, EXPLORER_UID, PHOTO)
    var signedInWhileCancelling: String? = null
    val watched =
        object : ProofUploadQueue by queue {
          override suspend fun cancelAll(): Result<Unit> {
            signedInWhileCancelling = repository.currentUserId.value
            return queue.cancelAll()
          }
        }

    viewModel(watched).signOut()

    assertEquals(EXPLORER_UID, signedInWhileCancelling)
    assertEquals(1, queue.cancelAllCount)
    assertTrue(queue.waiting.first().isEmpty())
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenCancellingTheQueueFails_stillSignsOut() = runTest {
    queue.enqueue(RESERVATION_ID, VENUE_ID, EXPLORER_UID, PHOTO)
    queue.cancelFailure = IllegalStateException(UNAVAILABLE)

    viewModel().signOut()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenClearedWhileCancellingTheQueue_stillSignsOut() {
    val stuck =
        object : ProofUploadQueue by queue {
          override suspend fun cancelAll(): Result<Unit> = awaitCancellation()
        }
    viewModel(stuck).signOut()

    store.clear()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_withoutAQueue_asForAVenue_signsOut() {
    viewModel(queue = null).signOut()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_deletesThePhonesTokenWhileStillSignedIn() = runTest {
    savePhoneToken()
    var signedInWhileDeleting: String? = null
    val watched =
        object : NotificationTokenRepository by tokens {
          override suspend fun delete(uid: String, token: String): Result<Unit> {
            signedInWhileDeleting = repository.currentUserId.value
            return tokens.delete(uid, token)
          }
        }

    viewModel(tokens = watched).signOut()

    assertEquals(EXPLORER_UID, signedInWhileDeleting)
    assertTrue(tokens.tokensOf(EXPLORER_UID).isEmpty())
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_keepsTheUsersTokensOnOtherPhones() = runTest {
    savePhoneToken()
    tokens.save(EXPLORER_UID, OTHER_PHONE_ID).getOrThrow()

    viewModel().signOut()

    assertEquals(setOf(OTHER_PHONE_ID), tokens.tokensOf(EXPLORER_UID))
  }

  @Test
  fun signOut_whenDeletingTheTokenFails_stillSignsOut() = runTest {
    savePhoneToken()
    tokens.failure = IllegalStateException(UNAVAILABLE)

    viewModel().signOut()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenThePhonesIdIsUnavailable_stillSignsOut() = runTest {
    savePhoneToken()
    registration.idFailure = IllegalStateException(UNAVAILABLE)

    viewModel().signOut()

    assertEquals(setOf(registration.phoneId), tokens.tokensOf(EXPLORER_UID))
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenNobodyIsSignedIn_deletesNoToken() = runTest {
    savePhoneToken()
    repository.signOut()

    viewModel().signOut()

    assertEquals(setOf(registration.phoneId), tokens.tokensOf(EXPLORER_UID))
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenDeletingTheTokenNeverAnswers_signsOutAfterTheTimeout() = runTest {
    viewModel(tokens = offlineTokens).signOut()
    advanceTimeBy(ProfileViewModel.SIGN_OUT_TIMEOUT_MS - 1)
    runCurrent()
    assertNotNull(repository.currentUserId.value)

    advanceTimeBy(1)
    runCurrent()
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_hidingPresence_hidesTheExplorerWhileStillSignedIn() = runTest {
    showExplorer()
    var signedInWhileHiding: String? = null
    val watched =
        object : PresenceRepository by presence {
          override suspend fun hide(uid: String): Result<Unit> {
            signedInWhileHiding = repository.currentUserId.value
            return presence.hide(uid)
          }
        }

    viewModel(presence = watched).signOut(hidePresence = true)

    assertEquals(EXPLORER_UID, signedInWhileHiding)
    assertNull(presence.observeOwn(EXPLORER_UID).first())
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_hidingPresence_alsoDeletesThePhonesToken() = runTest {
    showExplorer()
    savePhoneToken()

    viewModel().signOut(hidePresence = true)

    assertNull(presence.observeOwn(EXPLORER_UID).first())
    assertTrue(tokens.tokensOf(EXPLORER_UID).isEmpty())
  }

  @Test
  fun signOut_withoutHidingPresence_leavesThePresence() = runTest {
    showExplorer()

    viewModel().signOut()

    assertNotNull(presence.observeOwn(EXPLORER_UID).first())
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenHidingFails_stillDeletesThePhonesTokenAndSignsOut() = runTest {
    showExplorer()
    savePhoneToken()
    presence.forcedFailure = IllegalStateException(UNAVAILABLE)

    viewModel().signOut(hidePresence = true)

    assertTrue(tokens.tokensOf(EXPLORER_UID).isEmpty())
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenNobodyIsSignedIn_hidesNobody() = runTest {
    showExplorer()
    repository.signOut()

    viewModel().signOut(hidePresence = true)

    assertNotNull(presence.observeOwn(EXPLORER_UID).first())
  }

  @Test
  fun signOut_whenHidingNeverAnswers_signsOutAfterTheTimeout() = runTest {
    viewModel(presence = offlinePresence).signOut(hidePresence = true)
    advanceTimeBy(ProfileViewModel.SIGN_OUT_TIMEOUT_MS - 1)
    runCurrent()
    assertNotNull(repository.currentUserId.value)

    advanceTimeBy(1)
    runCurrent()
    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenHidingAndDeletingTheTokenNeverAnswer_waitsForThemTogether() = runTest {
    viewModel(tokens = offlineTokens, presence = offlinePresence).signOut(hidePresence = true)
    advanceTimeBy(ProfileViewModel.SIGN_OUT_TIMEOUT_MS)
    runCurrent()

    assertNull(repository.currentUserId.value)
  }

  @Test
  fun signOut_whenClearedWhileHiding_stillSignsOut() {
    viewModel(presence = offlinePresence).signOut(hidePresence = true)

    store.clear()

    assertNull(repository.currentUserId.value)
  }

  private companion object {
    const val EXPLORER_UID = "explorer"
    const val UNAVAILABLE = "WorkManager unavailable"
    const val OTHER_PHONE_ID = "other-phone"
  }
}
