// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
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

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun restoresExistingSession() =
      runTest(dispatcher) {
        val vm = SessionViewModel(FakeAuthRepository("existing"))
        assertEquals(SessionState.Checking, vm.uiState.value)
        advanceUntilIdle()
        assertEquals(SessionState.SignedIn("existing"), vm.uiState.value)
      }

  @Test
  fun resolvesMissingSession() =
      runTest(dispatcher) {
        val vm = SessionViewModel(FakeAuthRepository())
        assertEquals(SessionState.Checking, vm.uiState.value)
        advanceUntilIdle()
        assertEquals(SessionState.SignedOut, vm.uiState.value)
      }

  @Test
  fun observesSignInAndAccountCreation() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository()
        val vm = SessionViewModel(repo)
        advanceUntilIdle()
        val uid = repo.addAccount("ada@around.test", "123456")
        repo.signInWithEmail("ada@around.test", "123456").getOrThrow()
        advanceUntilIdle()
        assertEquals(SessionState.SignedIn(uid), vm.uiState.value)
        repo.signOut()
        advanceUntilIdle()
        assertEquals(SessionState.SignedOut, vm.uiState.value)
        val created = repo.signUpWithEmail("new@around.test", "123456").getOrThrow()
        advanceUntilIdle()
        assertEquals(SessionState.SignedIn(created), vm.uiState.value)
      }

  @Test
  fun observesSignOut() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository("existing")
        val vm = SessionViewModel(repo)
        advanceUntilIdle()
        repo.signOut()
        advanceUntilIdle()
        assertEquals(SessionState.SignedOut, vm.uiState.value)
      }

  @Test
  fun signOutClearsCredentialOnce() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository("existing")
        var clears = 0
        SessionViewModel(repo) { clears++ }
        advanceUntilIdle()
        assertEquals(0, clears)
        repo.signOut()
        advanceUntilIdle()
        assertEquals(1, clears)
        repo.signOut()
        advanceUntilIdle()
        assertEquals(1, clears)
      }

  @Test
  fun startingSignedOutAndSigningInDoNotClearCredential() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository()
        var clears = 0
        SessionViewModel(repo) { clears++ }
        advanceUntilIdle()
        repo.signInWithGoogle("token")
        advanceUntilIdle()
        assertEquals(0, clears)
      }

  @Test
  fun failedClearDoesNotStopLaterSignOutsFromClearing() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository("restored")
        var clears = 0
        val vm =
            SessionViewModel(repo) {
              clears++
              error("unavailable")
            }
        advanceUntilIdle()
        repo.signOut()
        advanceUntilIdle()
        repo.signInWithGoogle("next")
        advanceUntilIdle()
        repo.signOut()
        advanceUntilIdle()
        assertEquals(2, clears)
        assertEquals(SessionState.SignedOut, vm.uiState.value)
      }

  @Test
  fun clearingSessionViewModelCancelsAPendingCredentialClear() =
      runTest(dispatcher) {
        val repo = FakeAuthRepository("existing")
        var cancelled = false
        val rootStore = ViewModelStore()
        rootStore.put(
            "session",
            SessionViewModel(repo) {
              try {
                awaitCancellation()
              } finally {
                cancelled = true
              }
            },
        )
        advanceUntilIdle()
        repo.signOut()
        advanceUntilIdle()
        rootStore.clear()
        advanceUntilIdle()
        assertTrue(cancelled)
      }

  @Test
  fun clearingSessionViewModelClearsItsChildStores() =
      runTest(dispatcher) {
        val vm = SessionViewModel(FakeAuthRepository("existing"))
        val rootStore = ViewModelStore()
        rootStore.put("session", vm)
        var childCleared = false
        val child =
            object : ViewModel() {
              override fun onCleared() {
                childCleared = true
              }
            }
        vm.signedInStoreOwner("existing").viewModelStore.put("child", child)
        rootStore.clear()
        assertTrue(childCleared)
      }
}
