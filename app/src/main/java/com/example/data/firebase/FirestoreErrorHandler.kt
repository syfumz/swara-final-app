package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val wireName: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

data class FirestoreErrorInfo(
    val error: String,
    val code: String,
    val operationType: String,
    val path: String,
    val authInfoJson: String,
)

/**
 * Logs structured JSON diagnostics for Firestore failures and returns a user-friendly summary.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String,
): String {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    val code = (exception as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"

    val providerInfo = JSONArray().apply {
        user?.providerData?.forEach { info ->
            put(
                JSONObject().apply {
                    put("providerId", info.providerId)
                    put("displayName", info.displayName ?: JSONObject.NULL)
                }
            )
        }
    }

    val authObj = JSONObject().apply {
        put("userId", user?.uid ?: JSONObject.NULL)
        put("email", user?.email ?: JSONObject.NULL)
        put("emailVerified", user?.isEmailVerified ?: false)
        put("isAnonymous", user?.isAnonymous ?: false)
        put("providerInfo", providerInfo)
    }

    val payload = JSONObject().apply {
        put("error", exception.message ?: exception.javaClass.simpleName)
        put("code", code)
        put("operationType", operationType.wireName)
        put("path", path)
        put("authInfo", authObj)
    }

    Log.e("FirestoreError", payload.toString(), exception)

    return when ((exception as? FirebaseFirestoreException)?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Cloud sync permission denied. Please sign in again."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Cloud sync offline. Changes will sync when reconnected."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Session expired. Please sign in with Google again."
        else -> exception.message?.take(120) ?: "Unable to sync with cloud database."
    }
}
