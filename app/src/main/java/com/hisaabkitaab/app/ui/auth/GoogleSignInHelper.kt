package com.hisaabkitaab.app.ui.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.hisaabkitaab.app.BuildConfig

sealed class GoogleSignInResult {
    data class Success(val idToken: String) : GoogleSignInResult()
    data object Cancelled : GoogleSignInResult()
    data class Error(val message: String) : GoogleSignInResult()
}

object GoogleSignInHelper {
    /**
     * Uses Google's official native Sign-In With Google Credential Manager button flow
     * (`GetSignInWithGoogleOption`), which works on all Android devices for any Google account
     * (including devices with One Tap prompts disabled and multi-account switching).
     */
    suspend fun requestGoogleIdToken(
        activityContext: Context,
        webClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID,
    ): GoogleSignInResult {
        val credentialManager = CredentialManager.create(activityContext)

        // Primary native flow: explicit "Continue with Google" account picker (works for all users & devices)
        val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(signInWithGoogleOption)
            .build()

        return try {
            val result = credentialManager.getCredential(
                context = activityContext,
                request = primaryRequest,
            )
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            GoogleSignInResult.Success(googleCred.idToken)
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            // Fallback to GetGoogleIdOption on older Play Services builds
            requestWithGoogleIdFallback(credentialManager, activityContext, webClientId)
        } catch (e: Exception) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed")
        }
    }

    private suspend fun requestWithGoogleIdFallback(
        credentialManager: CredentialManager,
        activityContext: Context,
        webClientId: String,
    ): GoogleSignInResult {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()

        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()

        return try {
            val result = credentialManager.getCredential(
                context = activityContext,
                request = fallbackRequest,
            )
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            GoogleSignInResult.Success(googleCred.idToken)
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            GoogleSignInResult.Error(
                "No Google account found on this device. Please sign into a Google account in Android Settings and try again."
            )
        } catch (e: Exception) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed")
        }
    }
}
