package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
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
import java.security.MessageDigest
import java.util.Locale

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
 * Reads the active APK signing certificate SHA-1 fingerprint (uppercase colon-separated hex)
 * so real-device users can verify or register the exact SHA-1 in Firebase Console.
 */
@Suppress("DEPRECATION")
fun getAppSigningSha1(context: Context): String? {
    return runCatching {
        val packageManager = context.packageManager
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            val signingInfo = info.signingInfo ?: return@runCatching null
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signatures?.firstOrNull()?.toByteArray()
        } else {
            val info = packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNATURES,
            )
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return@runCatching null

        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { byte ->
            "%02X".format(Locale.US, byte)
        }
    }.onFailure { err ->
        Log.w("Auth", "Unable to read app signing SHA-1", err)
    }.getOrNull()
}

/**
 * Reads the active app version name safely from PackageManager.
 */
fun getAppVersionName(context: Context): String {
    return runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
    }.getOrDefault("1.0")
}

/**
 * Returns the app's numeric versionCode (longVersionCode on API 28+).
 */
fun getAppVersionCode(context: Context): Long {
    return runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }.getOrDefault(1L)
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

fun isFirebaseConfigured(context: Context): Boolean = isFirebaseReady(context)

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
        exchangeGoogleCredentialWithFirebase(result.credential)
            .onSuccess { firebaseUser -> onSignedIn(firebaseUser) }
            .onFailure { err -> Log.d("Auth", "Auto sign-in token exchange skipped: ${err.message}") }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: NoCredentialException) {
        Log.d("Auth", "No returning Google credential available for auto sign-in")
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Auto sign-in dismissed by user", e)
    } catch (e: GetCredentialException) {
        Log.d("Auth", "Auto sign-in skipped (${e.type}): ${e.message}")
    } catch (e: Exception) {
        Log.w("Auth", "Auto sign-in failed", e)
    }
}

/**
 * Launches the interactive Sign in with Google sheet using GetSignInWithGoogleOption.
 * Never mixes multiple credential options into one GetCredentialRequest.
 * Always surfaces clear diagnostics instead of failing silently on real Android devices.
 */
suspend fun onGoogleSignInClicked(
    context: Context,
    onLoadingChange: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onSignedIn: (FirebaseUser) -> Unit,
) {
    val activity = context.findActivity()
    if (activity == null) {
        onError("Tidak dapat membuka dialog login Google dari layar ini.")
        return
    }

    if (!isFirebaseReady(context)) {
        onError("Konfigurasi Firebase (google-services.json) tidak ditemukan pada build APK ini.")
        return
    }

    val serverClientId = resolveDefaultWebClientId(context)
    if (serverClientId == null) {
        onError("Konfigurasi Google Sign-In (default_web_client_id) belum tersedia. Pastikan SHA-1 terdaftar di Firebase.")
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
        exchangeGoogleCredentialWithFirebase(result.credential)
            .onSuccess { firebaseUser ->
                onSignedIn(firebaseUser)
            }
            .onFailure { err ->
                Log.e("Auth", "Firebase credential exchange failed", err)
                onError(
                    err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Gagal memverifikasi akun Google ke Firebase. Periksa SHA-1 APK di menu Informasi."
                )
            }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: GetCredentialCancellationException) {
        // On several Android OEMs / GMS builds, SHA-1 OAuth mismatches surface as cancellation
        // right after selecting an account. Surface an explicit hint instead of staying silent.
        Log.w("Auth", "Google sign-in cancelled or rejected (${e.type}): ${e.errorMessage}", e)
        onError(
            "Login Google dibatalkan atau ditolak oleh Google Play Services. " +
                "Jika sudah memilih akun, pastikan SHA-1 APK di menu Informasi sudah terdaftar di Firebase Console."
        )
    } catch (e: NoCredentialException) {
        Log.w("Auth", "No Google account available on device", e)
        onError("Tidak ada akun Google aktif di perangkat ini. Tambahkan akun di Pengaturan HP lalu coba lagi.")
    } catch (e: GetCredentialException) {
        Log.w("Auth", "Google sign-in credential error (${e.type}): ${e.errorMessage}", e)
        val rawDetail = e.errorMessage?.toString().orEmpty()
        val combined = "${e.type} $rawDetail"
        val isDeveloperOrShaError = combined.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            combined.contains("10", ignoreCase = true) ||
            combined.contains("misconfig", ignoreCase = true) ||
            combined.contains("reauth", ignoreCase = true) ||
            combined.contains("sha", ignoreCase = true) ||
            combined.contains("caller", ignoreCase = true)

        onError(
            if (isDeveloperOrShaError) {
                "SHA-1 APK tidak cocok dengan konfigurasi Firebase (Developer Error). " +
                    "Buka menu Informasi untuk menyalin SHA-1 APK ini lalu daftarkan di Firebase Console."
            } else {
                rawDetail.takeIf { it.isNotBlank() }
                    ?: "Login Google gagal (${e.type}). Periksa koneksi dan SHA-1 APK di menu Informasi."
            }
        )
    } catch (e: Exception) {
        Log.e("Auth", "Unexpected Google sign-in failure", e)
        onError(e.localizedMessage ?: "Login Google gagal. Silakan coba lagi.")
    } finally {
        onLoadingChange(false)
    }
}

private suspend fun exchangeGoogleCredentialWithFirebase(
    credential: androidx.credentials.Credential,
): Result<FirebaseUser> {
    if (credential is CustomCredential &&
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        return runCatching {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val auth = Firebase.auth
            val authResult = auth.signInWithCredential(firebaseCredential).await()
            authResult.user
                ?: throw IllegalStateException("Firebase tidak mengembalikan data pengguna.")
        }
    }
    return Result.failure(
        IllegalStateException("Tipe kredensial Google tidak dikenali (${credential.type}).")
    )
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
