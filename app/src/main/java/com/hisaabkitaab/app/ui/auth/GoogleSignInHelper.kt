package com.hisaabkitaab.app.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object GoogleSignInHelper {
    /**
     * Uses Google's official native Sign-In With Google Credential Manager button flow
     * (`GetSignInWithGoogleOption`) with automatic fallback to `GetGoogleIdOption` on older
     * Android / Play Services versions.
     */
    suspend fun requestGoogleIdToken(
        context: Context,
        webClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID,
    ): GoogleSignInResult {
        val activityContext: Context = context.findActivity() ?: context
        val credentialManager = CredentialManager.create(activityContext)

        // Primary native flow: explicit "Continue with Google" account picker
        val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(signInWithGoogleOption)
            .build()

        var primaryError: Exception? = null
        try {
            val result = credentialManager.getCredential(
                context = activityContext,
                request = primaryRequest,
            )
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            return GoogleSignInResult.Success(googleCred.idToken)
        } catch (_: GetCredentialCancellationException) {
            return GoogleSignInResult.Cancelled
        } catch (e: GetCredentialException) {
            primaryError = e
        } catch (e: Exception) {
            primaryError = e
        }

        // Automatic fallback: GetGoogleIdOption works on older Google Play Services / OEM builds
        // where GetSignInWithGoogleOption throws custom/unsupported/no-credential exceptions.
        return requestWithGoogleIdFallback(
            credentialManager = credentialManager,
            activityContext = activityContext,
            webClientId = webClientId,
            primaryError = primaryError,
        )
    }

    private suspend fun requestWithGoogleIdFallback(
        credentialManager: CredentialManager,
        activityContext: Context,
        webClientId: String,
        primaryError: Exception?,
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
        } catch (e: NoCredentialException) {
            GoogleSignInResult.Error(
                formatDiagnosticError(primaryError ?: e, isNoCredential = true)
            )
        } catch (e: GetCredentialProviderConfigurationException) {
            GoogleSignInResult.Error(
                "Google Play Services needs to be updated on this device for native Google Sign-In. Please update Google Play Services in Play Store and try again."
            )
        } catch (e: GetCredentialUnsupportedException) {
            GoogleSignInResult.Error(
                "This device does not support Google Credential Manager. Please update Google Play Services and try again."
            )
        } catch (e: Exception) {
            GoogleSignInResult.Error(formatDiagnosticError(e, isNoCredential = false))
        }
    }

    private fun formatDiagnosticError(error: Exception, isNoCredential: Boolean): String {
        val raw = error.localizedMessage.orEmpty()
        if (raw.contains("28436") || raw.contains("28444") || raw.contains("Developer console", ignoreCase = true)) {
            return "Google Sign-In app verification failed (SHA-1/OAuth config). Please update to the latest APK or verify Release SHA-1 in Google Cloud Console."
        }
        if (isNoCredential) {
            return "No eligible Google account found. Make sure a Google account is signed in under Android Settings → Accounts, and that Google Play Services is up to date."
        }
        return raw.ifBlank { "Google Sign-In failed (${error.javaClass.simpleName}). Please try again." }
    }
}
