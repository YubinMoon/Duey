package com.terry.duey.auth

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.terry.duey.BuildConfig

suspend fun requestGoogleIdToken(
    credentialManager: CredentialManager,
    context: Context,
): String? {
    Log.d(
        TAG,
        "Google sign-in config appEnv=${BuildConfig.APP_ENV}, webClientIdPresent=${BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()}",
    )
    if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
        Log.w(TAG, "Google sign-in skipped: GOOGLE_WEB_CLIENT_ID is blank")
        return null
    }

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(
            GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .build(),
        )
        .build()
    Log.d(TAG, "Google credential request built")

    return try {
        Log.d(TAG, "Requesting Google credential")
        val credential = credentialManager.getCredential(context, request).credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            GoogleIdTokenCredential.createFrom(credential.data).idToken.also { token ->
                Log.d(TAG, "Google ID token received length=${token.length}")
            }
        } else {
            Log.w(TAG, "Unexpected credential type=${credential::class.java.name}")
            null
        }
    } catch (exception: GetCredentialException) {
        Log.w(TAG, "Google credential request failed: ${exception::class.java.simpleName}: ${exception.message}", exception)
        null
    } catch (exception: RuntimeException) {
        Log.w(TAG, "Google credential parsing failed: ${exception::class.java.simpleName}: ${exception.message}", exception)
        null
    }
}

private const val TAG = "DueyGoogleSignIn"
