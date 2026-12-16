// Co-authored-by: OpenAI Codex
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.auth

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.auth.AuthError
import com.github.aroundteam2026.aroundapp.model.auth.AuthRepository
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.model.user.FakePendingRoleStore
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import com.github.aroundteam2026.aroundapp.model.user.PendingRole
import com.github.aroundteam2026.aroundapp.model.user.ProfileSetup
import com.github.aroundteam2026.aroundapp.model.user.Role
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val connectivity = FakeConnectivityRepository()
  private lateinit var repo: FakeAuthRepository
  private lateinit var vm: AuthViewModel

  @Before
  fun setUp() {
    // viewModelScope runs on Dispatchers.Main, which unit tests must replace.
    Dispatchers.setMain(dispatcher)
    repo = FakeAuthRepository()
    vm = AuthViewModel(repo, connectivity)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun fill(email: String, password: String) {
    vm.onEmailChange(email)
    vm.onPasswordChange(password)
    vm.onPasswordConfirmationChange(password)
  }

  @Test
  fun signInWithValidCredentialsSignsTheUserIn() =
      runTest(dispatcher) {
        val uid = repo.addAccount("ada@around.test", PASSWORD)
        fill("ada@around.test", PASSWORD)
        vm.signIn()
        advanceUntilIdle()
        assertEquals(uid, repo.currentUserId.value)
        assertEquals(AuthUiState(), vm.uiState.value)
      }

  @Test
  fun signUpWithValidInputCreatesAnAccountAndSignsIn() =
      runTest(dispatcher) {
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertNotNull(repo.currentUserId.value)
        assertEquals(AuthUiState(), vm.uiState.value)
      }

  @Test
  fun invalidEmailIsRejectedWithoutCallingTheRepository() =
      runTest(dispatcher) {
        // If the repository were called, it would consume this error.
        repo.nextError = AuthError.Network
        fill("not-an-email", PASSWORD)
        vm.signIn()
        advanceUntilIdle()
        assertEquals(AuthFormError.INVALID_EMAIL, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
      }

  @Test
  fun signInWithEmptyPasswordIsRejectedWithoutCallingTheRepository() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", "")
        vm.signIn()
        advanceUntilIdle()
        assertEquals(AuthFormError.EMPTY_PASSWORD, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
      }

  @Test
  fun signUpWithShortPasswordIsRejectedWithoutCallingTheRepository() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", "12345")
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.PASSWORD_TOO_SHORT, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
      }

  @Test
  fun wrongPasswordShowsWrongCredentialsAndKeepsTheForm() =
      runTest(dispatcher) {
        repo.addAccount("ada@around.test", PASSWORD)
        fill("ada@around.test", "wrong-password")
        vm.signIn()
        advanceUntilIdle()
        assertEquals(AuthFormError.WRONG_CREDENTIALS, vm.uiState.value.error)
        assertEquals("ada@around.test", vm.uiState.value.email)
        assertNull(repo.currentUserId.value)
      }

  @Test
  fun takenEmailShowsEmailTaken() =
      runTest(dispatcher) {
        repo.addAccount("ada@around.test", PASSWORD)
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.EMAIL_TAKEN, vm.uiState.value.error)
      }

  @Test
  fun networkFailureShowsNetworkError() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.NETWORK, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
      }

  @Test
  fun isLoadingWhileTheRequestRuns() =
      runTest(dispatcher) {
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        assertTrue(vm.uiState.value.isLoading)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
      }

  @Test
  fun secondSubmitWhileLoadingIsIgnored() =
      runTest(dispatcher) {
        // Only the first call fails; a second call would succeed and clear the error.
        repo.nextError = AuthError.Network
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.NETWORK, vm.uiState.value.error)
        assertNull(repo.currentUserId.value)
      }

  @Test
  fun typingAnEmailClearsThePreviousError() =
      runTest(dispatcher) {
        fill("not-an-email", PASSWORD)
        vm.signIn()
        assertEquals(AuthFormError.INVALID_EMAIL, vm.uiState.value.error)
        vm.onEmailChange("ada@around.test")
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun typingAPasswordClearsThePreviousError() =
      runTest(dispatcher) {
        fill("ada@around.test", "")
        vm.signIn()
        assertEquals(AuthFormError.EMPTY_PASSWORD, vm.uiState.value.error)
        vm.onPasswordChange(PASSWORD)
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun signUpWithInvalidEmailIsRejectedWithoutCallingTheRepository() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("not-an-email", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.INVALID_EMAIL, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
      }

  @Test
  fun emailWithSurroundingSpacesIsAccepted() =
      runTest(dispatcher) {
        val uid = repo.addAccount("ada@around.test", PASSWORD)
        fill("  ada@around.test ", PASSWORD)
        vm.signIn()
        advanceUntilIdle()
        assertEquals(uid, repo.currentUserId.value)
      }

  @Test
  fun repositoryInvalidEmailShowsInvalidEmail() =
      runTest(dispatcher) {
        // The repository can be stricter than the local check, e.g. Firebase.
        repo.nextError = AuthError.InvalidEmail
        fill("ada@around.test", PASSWORD)
        vm.signIn()
        advanceUntilIdle()
        assertEquals(AuthFormError.INVALID_EMAIL, vm.uiState.value.error)
      }

  @Test
  fun repositoryWeakPasswordShowsPasswordTooShort() =
      runTest(dispatcher) {
        repo.nextError = AuthError.WeakPassword
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.PASSWORD_TOO_SHORT, vm.uiState.value.error)
      }

  @Test
  fun unexpectedRepositoryErrorShowsUnknown() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Unknown(IllegalStateException("boom"))
        fill("ada@around.test", PASSWORD)
        vm.signIn()
        advanceUntilIdle()
        assertEquals(AuthFormError.UNKNOWN, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
      }

  @Test
  fun factoryCreatesAViewModelBackedByTheGivenRepository() =
      runTest(dispatcher) {
        val created =
            AuthViewModel.factory(TestAppContainer(auth = repo, connectivity = connectivity))
                .create(AuthViewModel::class.java, CreationExtras.Empty)
        val uid = repo.addAccount("ada@around.test", PASSWORD)
        created.onEmailChange("ada@around.test")
        created.onPasswordChange(PASSWORD)
        created.signIn()
        advanceUntilIdle()
        assertEquals(uid, repo.currentUserId.value)
      }

  @Test
  fun mismatchedConfirmationIsRejectedWithoutCallingTheRepository() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", PASSWORD)
        vm.onPasswordConfirmationChange("different")
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.PASSWORD_MISMATCH, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
        assertNull(repo.currentUserId.value)
      }

  @Test
  fun emptyConfirmationIsRejectedAndTypingConfirmationClearsTheError() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", PASSWORD)
        vm.onPasswordConfirmationChange("")
        vm.signUp()
        assertEquals(AuthFormError.PASSWORD_MISMATCH, vm.uiState.value.error)
        assertEquals(AuthError.Network, repo.nextError)
        vm.onPasswordConfirmationChange(PASSWORD)
        assertEquals(PASSWORD, vm.uiState.value.passwordConfirmation)
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun signInDoesNotRequirePasswordConfirmation() =
      runTest(dispatcher) {
        val uid = repo.addAccount("ada@around.test", PASSWORD)
        fill("ada@around.test", PASSWORD)
        vm.onPasswordConfirmationChange("")
        vm.signIn()
        advanceUntilIdle()
        assertEquals(uid, repo.currentUserId.value)
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun sixCharacterPasswordReachesTheRepository() =
      runTest(dispatcher) {
        fill("ada@around.test", "123456")
        vm.signUp()
        advanceUntilIdle()
        assertNotNull(repo.currentUserId.value)
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun resubmittingClearsThePreviousErrorWhileLoading() =
      runTest(dispatcher) {
        repo.nextError = AuthError.Network
        fill("ada@around.test", PASSWORD)
        vm.signUp()
        advanceUntilIdle()
        assertEquals(AuthFormError.NETWORK, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
        vm.signUp()
        assertTrue(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.error)
        advanceUntilIdle()
        assertNotNull(repo.currentUserId.value)
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.error)
      }

  @Test
  fun switchingModesClearsConfirmationAndErrorButKeepsCredentials() =
      runTest(dispatcher) {
        fill("ada@around.test", PASSWORD)
        vm.onPasswordConfirmationChange("different")
        vm.signUp()
        assertEquals(AuthFormError.PASSWORD_MISMATCH, vm.uiState.value.error)

        vm.onModeChange()

        assertEquals("", vm.uiState.value.passwordConfirmation)
        assertNull(vm.uiState.value.error)
        assertEquals("ada@around.test", vm.uiState.value.email)
        assertEquals(PASSWORD, vm.uiState.value.password)
        assertFalse(vm.uiState.value.isLoading)
      }

  @Test
  fun googleSignInDiscardsAnAbandonedChoiceBeforeAuthenticating() =
      runTest(dispatcher) {
        val pending = FakePendingRoleStore(PendingRole(Role.VENUE, null))
        val users = FakeUserRepository()
        val setup = ProfileSetup(repo, users, pending)
        val observed =
            object : AuthRepository by repo {
              override suspend fun signInWithGoogle(idToken: String): Result<String> {
                assertNull(pending.pending)
                assertEquals("token", idToken)
                return repo.signInWithGoogle(idToken)
              }
            }
        val form = AuthViewModel(observed, connectivity, setup)
        form.beginGoogleSignIn()
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertNotNull(repo.currentUserId.value)
        assertNull(users.getUser(repo.currentUserId.value!!))
        assertEquals(AuthUiState(), form.uiState.value)
      }

  @Test
  fun googleSignupRecordsTheChosenRoleBeforeAuthenticating() =
      runTest(dispatcher) {
        val pending = FakePendingRoleStore()
        val setup = ProfileSetup(repo, FakeUserRepository(), pending)
        val observed =
            object : AuthRepository by repo {
              override suspend fun signUpWithGoogle(idToken: String): Result<String> {
                assertEquals(Role.VENUE, pending.pending?.role)
                assertNull(pending.pending?.uid)
                return repo.signUpWithGoogle(idToken)
              }
            }
        val form = AuthViewModel(observed, connectivity, setup)
        assertTrue(form.beginGoogleSignIn(Role.VENUE))
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertNotNull(repo.currentUserId.value)
        assertEquals(Role.VENUE, pending.pending?.role)
      }

  @Test
  fun cancellingGoogleSignupAfterSavingChoiceDiscardsPendingRole() =
      runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val pending = FakePendingRoleStore()
        val delayed =
            object : AuthRepository by repo {
              override suspend fun signUpWithGoogle(idToken: String): Result<String> {
                gate.await()
                return repo.signUpWithGoogle(idToken)
              }
            }
        val form =
            AuthViewModel(
                delayed,
                connectivity,
                ProfileSetup(delayed, FakeUserRepository(), pending),
            )
        assertTrue(form.beginGoogleSignIn(Role.VENUE))
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        runCurrent()
        assertEquals(Role.VENUE, pending.pending?.role)

        form.viewModelScope.cancel()
        advanceUntilIdle()

        assertNull(pending.pending)
        assertNull(repo.currentUserId.value)
      }

  @Test
  fun googleSignupDoesNotAuthenticateWhenTheRoleCannotBeSaved() =
      runTest(dispatcher) {
        val pending = FakePendingRoleStore().apply { failSave = true }
        val form =
            AuthViewModel(repo, connectivity, ProfileSetup(repo, FakeUserRepository(), pending))
        assertTrue(form.beginGoogleSignIn(Role.VENUE))
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertNull(repo.currentUserId.value)
        assertEquals(AuthFormError.ACCOUNT_SETUP, form.uiState.value.error)
        assertFalse(form.uiState.value.isLoading)
      }

  @Test
  fun googleCredentialOutcomesReleaseTheFormWithoutChangingFields() =
      runTest(dispatcher) {
        fill("ada@around.test", PASSWORD)
        val outcomes =
            listOf(
                GoogleCredentialResult.Cancelled to null,
                GoogleCredentialResult.Unavailable to AuthFormError.GOOGLE_UNAVAILABLE,
                GoogleCredentialResult.Misconfigured to AuthFormError.GOOGLE_CONFIGURATION,
                GoogleCredentialResult.Failed to AuthFormError.UNKNOWN,
            )
        outcomes.forEach { (result, expected) ->
          assertTrue(vm.beginGoogleSignIn())
          vm.onGoogleCredential(result)
          assertEquals(result.toString(), expected, vm.uiState.value.error)
          assertFalse(vm.uiState.value.isLoading)
          assertEquals(PASSWORD, vm.uiState.value.password)
          assertNull(repo.currentUserId.value)
        }
      }

  @Test
  fun offlineGoogleSignInShowsTheNetworkErrorWithoutOpeningTheChooser() =
      runTest(dispatcher) {
        connectivity.online.value = false
        runCurrent()
        listOf(null, Role.EXPLORER, Role.VENUE).forEach { role ->
          vm.onModeChange()
          assertFalse(role.toString(), vm.beginGoogleSignIn(role))
          assertEquals(role.toString(), AuthFormError.NETWORK, vm.uiState.value.error)
          // Nothing waits for Google, so a late result is ignored
          vm.onGoogleCredential(GoogleCredentialResult.Token("token"))
          advanceUntilIdle()
          assertNull(repo.currentUserId.value)
        }
      }

  @Test
  fun googleChooserEndingAfterTheConnectionDropsShowsTheNetworkError() =
      runTest(dispatcher) {
        listOf(
                GoogleCredentialResult.Cancelled,
                GoogleCredentialResult.Unavailable,
                GoogleCredentialResult.Failed,
            )
            .forEach { result ->
              connectivity.online.value = true
              runCurrent()
              assertTrue(vm.beginGoogleSignIn())
              connectivity.online.value = false
              runCurrent()
              vm.onGoogleCredential(result)
              assertEquals(result.toString(), AuthFormError.NETWORK, vm.uiState.value.error)
              assertFalse(vm.uiState.value.isLoading)
            }
      }

  @Test
  fun failedGooglePreparationNeverAuthenticates() =
      runTest(dispatcher) {
        val pending = FakePendingRoleStore().apply { failNextClear = true }
        val form =
            AuthViewModel(repo, connectivity, ProfileSetup(repo, FakeUserRepository(), pending))
        form.beginGoogleSignIn()
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertNull(repo.currentUserId.value)
        assertEquals(AuthFormError.ACCOUNT_SETUP, form.uiState.value.error)
        assertFalse(form.uiState.value.isLoading)
      }

  @Test
  fun googleExchangeFailureKeepsCredentialsAndAllowsRetry() =
      runTest(dispatcher) {
        fill("ada@around.test", PASSWORD)
        repo.nextError = AuthError.Network
        vm.beginGoogleSignIn()
        vm.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertEquals(AuthFormError.NETWORK, vm.uiState.value.error)
        assertEquals(PASSWORD, vm.uiState.value.password)
        assertTrue(vm.beginGoogleSignIn())
        vm.onGoogleCredential(GoogleCredentialResult.Token("token"))
        advanceUntilIdle()
        assertEquals(AuthUiState(), vm.uiState.value)
      }

  @Test
  fun chooserCancellationCannotReleaseOrDuplicateAnExchange() =
      runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val delayed =
            object : AuthRepository by repo {
              override suspend fun signInWithGoogle(idToken: String): Result<String> {
                calls++
                gate.await()
                return repo.signInWithGoogle(idToken)
              }
            }
        val form = AuthViewModel(delayed, connectivity)
        form.beginGoogleSignIn()
        form.onGoogleCredential(GoogleCredentialResult.Token("token"))
        form.onGoogleCredential(GoogleCredentialResult.Token("duplicate"))
        advanceUntilIdle()
        form.cancelGoogleSignIn()
        assertTrue(form.uiState.value.isLoading)
        assertFalse(form.beginGoogleSignIn())
        assertEquals(1, calls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(AuthUiState(), form.uiState.value)
      }

  private companion object {
    const val PASSWORD = "password123"
  }
}
