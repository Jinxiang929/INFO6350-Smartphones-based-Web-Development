package com.example.oneconnect.ui

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

internal suspend fun requestGoogleIdToken(
    activity: Activity,
    serverClientId: String,
    nonce: String
): String {
    val option = GetSignInWithGoogleOption.Builder(serverClientId)
        .setNonce(nonce)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(option)
        .build()

    val credential = CredentialManager.create(activity)
        .getCredential(context = activity, request = request)
        .credential
    if (credential !is CustomCredential ||
        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        throw GetCredentialUnsupportedException("Unexpected Google credential.")
    }

    return GoogleIdTokenCredential.createFrom(credential.data).idToken
}