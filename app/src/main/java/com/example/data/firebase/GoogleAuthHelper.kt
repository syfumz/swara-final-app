package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Safely unwraps any ContextWrapper hierarchy to locate the hosting Activity
 * required by Jetpack CredentialManager on Android 14+/API 36.
 */
tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Resolves Firebase's generated default_web_client_id string resource dynamically at runtime.
 * Avoids a compile-time R.string reference error when CI builds run with missing google-services.json.
 */
@Suppress("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName,
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
}

private fun isFirebaseReady(context: Context): Boolean {
    return runCatching {
        FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
    }.getOrDefault(false)
}

/**
 * Silently attempts returning-user Google Sign-In on launch using GetGoogleIdOption.
 * Exactly one option is passed per GetCredentialRequest (API 36 compatibility).
 */
suspend fun attemptAutoSignIn(
    context: Context,
    onSignedIn: (FirebaseUser) -> Unit,
) {
    val activity = context.findActivity() ?: return
    if (!isFirebaseReady(context)) return
    val serverClientId = resolveDefaultWebClientId(context) ?: return

    val credentialManager = CredentialManager.create(activity)
    val googleIdOption = GetGoogleIdOption.Builder()
        .setServerClientId(serverClientId)
        .setFilterByAuthorizedAccounts(true)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    try {
        val result = credentialManager.getCredential(
            context = activity,
            request = request,
        )
        val firebaseUser = exchangeGoogleCredentialWithFirebase(result.credential)
        if (firebaseUser != null) {
            onSignedIn(firebaseUser)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: NoCredentialException) {
        Log.d("Auth", "No returning Google credential available for auto sign-in")
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Auto sign-in dismissed by user", e)
    } catch (e: GetCredentialException) {
        Log.d("Auth", "Auto sign-in skipped: ${e.message}")
    } catch (e: Exception) {
        Log.w("Auth", "Auto sign-in failed", e)
    }
}

/**
 * Launches the interactive Sign in with Google sheet using GetSignInWithGoogleOption.
 * Never mixes multiple credential options into one GetCredentialRequest.
 */
suspend fun onGoogleSignInClicked(
    context: Context,
    onLoadingChange: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onSignedIn: (FirebaseUser) -> Unit,
) {
    val activity = context.findActivity()
    if (activity == null) {
        onError("Unable to open sign-in dialog from this screen.")
        return
    }

    if (!isFirebaseReady(context)) {
        onError("Firebase configuration (google-services.json) is missing in this build.")
        return
    }

    val serverClientId = resolveDefaultWebClientId(context)

    if (serverClientId == null) {
        onError("Google Sign-In configuration (default_web_client_id) is missing in this build.")
        return
    }

    onError(null)
    onLoadingChange(true)

    val credentialManager = CredentialManager.create(activity)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    try {
        val result = credentialManager.getCredential(
            context = activity,
            request = request,
        )
        val firebaseUser = exchangeGoogleCredentialWithFirebase(result.credential)
        if (firebaseUser != null) {
            onSignedIn(firebaseUser)
        } else {
            onError("Could not verify Google account. Please try again.")
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Google sign-in cancelled by user", e)
    } catch (e: NoCredentialException) {
        Log.w("Auth", "No Google account available on device", e)
        onError("No Google account found on this device. Add one in Settings and try again.")
    } catch (e: GetCredentialException) {
        Log.w("Auth", "Google sign-in credential error", e)
        onError(e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
            ?: "Google Sign-In failed. Check your connection and try again.")
    } catch (e: Exception) {
        Log.e("Auth", "Unexpected Google sign-in failure", e)
        onError(e.localizedMessage ?: "Sign-in failed. Please try again.")
    } finally {
        onLoadingChange(false)
    }
}

private suspend fun exchangeGoogleCredentialWithFirebase(
    credential: androidx.credentials.Credential,
): FirebaseUser? {
    if (credential is CustomCredential &&
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
        val auth = runCatching { Firebase.auth }.getOrNull() ?: return null
        val authResult = auth.signInWithCredential(firebaseCredential).await()
        return authResult.user
    }
    return null
}

/**
 * Clears Credential Manager state BEFORE signing out of Firebase Auth inside NonCancellable
 * so the next sign-in cleanly prompts account selection.
 */
suspend fun signOutWithCredentialClear(context: Context) {
    withContext(NonCancellable) {
        val credentialManager = CredentialManager.create(context)
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }.onFailure { err ->
            Log.w("Auth", "Failed to clear credential state before sign-out", err)
        }
        if (isFirebaseReady(context)) {
            runCatching { Firebase.auth.signOut() }
                .onFailure { err -> Log.w("Auth", "Failed to sign out of FirebaseAuth", err) }
        }
    }
}
