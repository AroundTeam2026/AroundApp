// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.auth

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/**
 * Gets a Google ID token from the user. It is in the UI layer because Android's account chooser
 * needs an activity, and an interface so that tests can answer in its place.
 */
fun interface GoogleSignInClient {
  /** Asks the user to pick a Google account and returns its ID token or why there is none. */
  suspend fun requestToken(): GoogleCredentialResult
}

/** Remembers an Activity-context client only for this composition's lifetime. */
@Composable
internal fun rememberGoogleSignInClient(): GoogleSignInClient {
  val context = LocalContext.current
  return remember(context) { CredentialManagerGoogleSignInClient(context) }
}

/**
 * Asks through Android's Credential Manager, with the flow meant for a Google button, which also
 * lets the user add an account to the phone.
 *
 * @param context the activity the chooser opens over.
 * @param clientId the web OAuth client id; without one, every request is
 *   [GoogleCredentialResult.Misconfigured].
 */
internal class CredentialManagerGoogleSignInClient(
    private val context: Context,
    private val clientId: String? = webClientId(context),
    private val manager: CredentialManager = CredentialManager.create(context),
) : GoogleSignInClient {
  override suspend fun requestToken(): GoogleCredentialResult {
    val configuredClientId = clientId ?: return GoogleCredentialResult.Misconfigured
    return try {
      val request =
          GetCredentialRequest.Builder()
              .addCredentialOption(GetSignInWithGoogleOption.Builder(configuredClientId).build())
              .build()
      val credential = manager.getCredential(context, request).credential
      if (
          credential is CustomCredential &&
              credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        GoogleCredentialResult.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken)
      } else GoogleCredentialResult.Failed
    } catch (_: GetCredentialCancellationException) {
      GoogleCredentialResult.Cancelled
    } catch (_: NoCredentialException) {
      GoogleCredentialResult.Unavailable
    } catch (_: GetCredentialProviderConfigurationException) {
      GoogleCredentialResult.Unavailable
    } catch (_: GetCredentialUnsupportedException) {
      GoogleCredentialResult.Unavailable
    } catch (_: GoogleIdTokenParsingException) {
      GoogleCredentialResult.Failed
    } catch (_: GetCredentialException) {
      GoogleCredentialResult.Failed
    }
  }
}

/**
 * The web OAuth client id of this build, or null if it has none. It is looked up by name because
 * the resource is generated from `google-services.json`: an old file doesn't have it, and
 * `R.string` would then fail the build.
 */
@SuppressLint("DiscouragedApi")
internal fun webClientId(context: Context): String? {
  val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
  return if (id == 0) null else context.getString(id).takeIf { it.isNotBlank() }
}

/**
 * Clears Google's credential state. `SessionViewModel` calls it on sign-out; Firebase remains the
 * session source.
 */
internal suspend fun clearGoogleCredential(
    context: Context,
    manager: CredentialManager = CredentialManager.create(context),
) {
  manager.clearCredentialState(ClearCredentialStateRequest())
}
