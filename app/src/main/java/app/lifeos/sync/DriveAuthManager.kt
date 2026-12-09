package app.lifeos.sync

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.lifeos.core.prefs.UserPreferencesRepository
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface DriveAuthState {
    data class Authorized(val accessToken: String) : DriveAuthState
    data class ResolutionRequired(
        val pendingIntent: PendingIntent,
        val directIntent: Intent? = null
    ) : DriveAuthState
    data class Error(val message: String) : DriveAuthState
}

/**
 * Manages Google Drive authorization via Google Identity Services [AuthorizationClient]
 * using only the non-sensitive `drive.file` scope, with a [GoogleAuthUtil] fallback when
 * Play Services returns [CommonStatusCodes.INTERNAL_ERROR] (status 8).
 *
 * Security invariants:
 * - Never logs access tokens, account emails, or personal data.
 * - On HTTP 401 from Drive REST API, [clearAndReauthorize] clears the stale cached token
 *   via both GIS [AuthorizationClient.clearToken] and [GoogleAuthUtil.clearToken] before
 *   retrying [authorize] once.
 */
@Singleton
class DriveAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository
) {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    private val authorizationClient: AuthorizationClient by lazy {
        Identity.getAuthorizationClient(context)
    }

    private val requestedScopes: List<Scope> = listOf(Scope(DRIVE_FILE_SCOPE))

    @Volatile
    private var selectedAccount: Account? = null

    @Volatile
    private var awaitingRecoverableAuthConsent: Boolean = false

    @Volatile
    private var useGoogleAuthUtilFallback: Boolean = false

    fun setSelectedAccount(account: Account?) {
        selectedAccount = account
        awaitingRecoverableAuthConsent = false
        if (account == null) {
            useGoogleAuthUtilFallback = false
        }
    }

    fun getSelectedAccount(): Account? = selectedAccount

    /**
     * Authorizes directly with [GoogleAuthUtil.getToken] for an explicitly selected [account].
     * Used after the user selects an account via "Choose Google Account" so GIS status 8 is bypassed.
     */
    suspend fun authorizeWithAccount(account: Account): DriveAuthState {
        selectedAccount = account
        awaitingRecoverableAuthConsent = false
        useGoogleAuthUtilFallback = true
        return authorizeWithGoogleAuthUtil(account)
    }

    /**
     * Attempts authorization via [AuthorizationClient.authorize].
     * Retries once on transient [CommonStatusCodes.INTERNAL_ERROR] (status 8) and falls back
     * to [GoogleAuthUtil.getToken] when [selectedAccount] is set.
     */
    suspend fun authorize(preferGoogleAuthUtil: Boolean = false): DriveAuthState {
        awaitingRecoverableAuthConsent = false
        val account = selectedAccount
        if ((preferGoogleAuthUtil || useGoogleAuthUtilFallback) && account != null) {
            return authorizeWithGoogleAuthUtil(account)
        }

        var attempt = 0
        while (true) {
            try {
                val request = buildAuthorizationRequest()
                val result = authorizationClient.authorize(request).awaitResult()
                return mapAuthorizationResult(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.statusCode == CommonStatusCodes.INTERNAL_ERROR) {
                    if (attempt == 0) {
                        attempt++
                        delay(TRANSIENT_RETRY_DELAY_MS)
                        continue
                    }
                    return fallbackAfterInternalError("Drive authorization failed")
                }
                return DriveAuthState.Error(formatApiError("Drive authorization failed", e.statusCode))
            } catch (e: Exception) {
                return DriveAuthState.Error(e.message ?: "Drive authorization failed.")
            }
        }
    }

    /**
     * Parses the activity result returned after launching [DriveAuthState.ResolutionRequired.pendingIntent].
     * Handles both GIS [AuthorizationClient] consent intents and fallback [UserRecoverableAuthException]
     * consent flows, falling back to [GoogleAuthUtil] if GIS returns status 8.
     */
    suspend fun parseConsentResult(resultCode: Int, data: Intent?): DriveAuthState {
        if (awaitingRecoverableAuthConsent) {
            awaitingRecoverableAuthConsent = false
            if (resultCode != Activity.RESULT_OK) {
                return DriveAuthState.Error(
                    "Google Drive authorization was cancelled (resultCode=$resultCode)."
                )
            }
            val account = selectedAccount
                ?: return DriveAuthState.Error(CHOOSE_ACCOUNT_PROMPT)
            return authorizeWithGoogleAuthUtil(account)
        }

        if (data == null) {
            return DriveAuthState.Error(
                "Google Drive authorization was cancelled (resultCode=$resultCode)."
            )
        }

        return try {
            val result = authorizationClient.getAuthorizationResultFromIntent(data)
            val accessToken = result.accessToken
            when {
                !accessToken.isNullOrBlank() -> DriveAuthState.Authorized(accessToken)
                resultCode != Activity.RESULT_OK -> DriveAuthState.Error(
                    "Google Drive authorization was cancelled (resultCode=$resultCode)."
                )
                else -> DriveAuthState.Error("Google Drive did not return an access token.")
            }
        } catch (e: ApiException) {
            if (e.statusCode == CommonStatusCodes.INTERNAL_ERROR) {
                fallbackAfterInternalError("Drive consent failed")
            } else {
                DriveAuthState.Error(formatApiError("Drive consent failed", e.statusCode))
            }
        } catch (e: Exception) {
            DriveAuthState.Error(e.message ?: "Unable to read Drive authorization result.")
        }
    }

    /**
     * Clears [staleToken] from both the GIS token cache and [GoogleAuthUtil] token cache,
     * then retries [authorize] once. Used by the Drive REST client on HTTP 401 responses.
     */
    suspend fun clearAndReauthorize(staleToken: String): DriveAuthState {
        if (staleToken.isNotBlank()) {
            try {
                val clearRequest = ClearTokenRequest.builder()
                    .setToken(staleToken)
                    .build()
                authorizationClient.clearToken(clearRequest).awaitUnit()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Proceed to clear GoogleAuthUtil token and re-authorize.
            }

            try {
                withContext(ioDispatcher) {
                    @Suppress("DEPRECATION")
                    GoogleAuthUtil.clearToken(context, staleToken)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Proceed to re-authorize even if legacy token clearing failed.
            }
        }
        return authorize()
    }

    /**
     * Best-effort revocation of granted Drive access and local token clearing, followed by
     * clearing all persisted Drive backup preferences.
     */
    suspend fun disconnect() {
        try {
            val request = buildAuthorizationRequest()
            val result = authorizationClient.authorize(request).awaitResult()

            result.accessToken?.takeIf { it.isNotBlank() }?.let { token ->
                val clearRequest = ClearTokenRequest.builder()
                    .setToken(token)
                    .build()
                authorizationClient.clearToken(clearRequest).awaitUnit()

                withContext(ioDispatcher) {
                    @Suppress("DEPRECATION")
                    GoogleAuthUtil.clearToken(context, token)
                }
            }

            @Suppress("DEPRECATION")
            val account = result.toGoogleSignInAccount()?.account ?: selectedAccount
            if (account != null) {
                val revokeRequest = RevokeAccessRequest.builder()
                    .setAccount(account)
                    .setScopes(requestedScopes)
                    .build()
                authorizationClient.revokeAccess(revokeRequest).awaitUnit()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Always clear local Drive state even if offline or Play Services cannot revoke remotely.
        } finally {
            selectedAccount = null
            awaitingRecoverableAuthConsent = false
            preferencesRepository.clearDriveState()
        }
    }

    private suspend fun fallbackAfterInternalError(prefix: String): DriveAuthState {
        val account = selectedAccount
            ?: return DriveAuthState.Error("$prefix (status 8). $CHOOSE_ACCOUNT_PROMPT")
        return authorizeWithGoogleAuthUtil(account)
    }

    private suspend fun authorizeWithGoogleAuthUtil(account: Account): DriveAuthState =
        withContext(ioDispatcher) {
            try {
                val scope = "oauth2:$DRIVE_FILE_SCOPE"
                val token = GoogleAuthUtil.getToken(context, account, scope)
                if (!token.isNullOrBlank()) {
                    awaitingRecoverableAuthConsent = false
                    DriveAuthState.Authorized(token)
                } else {
                    DriveAuthState.Error("Google Drive authorization returned an empty access token.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UserRecoverableAuthException) {
                val recoveryIntent = e.intent
                if (recoveryIntent != null) {
                    awaitingRecoverableAuthConsent = true
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        REQUEST_CODE_RECOVERABLE_AUTH,
                        recoveryIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    DriveAuthState.ResolutionRequired(
                        pendingIntent = pendingIntent,
                        directIntent = recoveryIntent
                    )
                } else {
                    DriveAuthState.Error(
                        "Google Drive requires user consent, but no consent screen intent was returned."
                    )
                }
            } catch (e: GoogleAuthException) {
                DriveAuthState.Error(
                    e.message ?: "Google Drive token retrieval failed."
                )
            } catch (e: IOException) {
                DriveAuthState.Error(
                    e.message ?: "Network error while contacting Google Play Services."
                )
            } catch (e: Exception) {
                DriveAuthState.Error(
                    e.message ?: "Google Drive authorization failed."
                )
            }
        }

    private fun buildAuthorizationRequest(): AuthorizationRequest {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(requestedScopes)
        selectedAccount?.let { account ->
            builder.setAccount(account)
        }
        return builder.build()
    }

    private fun mapAuthorizationResult(result: AuthorizationResult): DriveAuthState {
        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent
            return if (pendingIntent != null) {
                DriveAuthState.ResolutionRequired(pendingIntent)
            } else {
                DriveAuthState.Error("Drive authorization requires user consent, but no intent was returned.")
            }
        }

        val accessToken = result.accessToken
        return if (!accessToken.isNullOrBlank()) {
            DriveAuthState.Authorized(accessToken)
        } else {
            DriveAuthState.Error("Drive authorization returned an empty access token.")
        }
    }

    private fun formatApiError(prefix: String, statusCode: Int): String =
        when (statusCode) {
            CommonStatusCodes.INTERNAL_ERROR ->
                "$prefix (status 8: Play Services internal error). $CHOOSE_ACCOUNT_PROMPT"

            CommonStatusCodes.DEVELOPER_ERROR ->
                "$prefix (status 10: OAuth client mismatch). Check package name app.lifeos " +
                    "and the APK signing SHA-1 in Google Cloud Console."

            else -> "$prefix (status $statusCode)."
        }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { result ->
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            }
            addOnFailureListener { exception ->
                if (continuation.isActive) {
                    continuation.resumeWithException(exception)
                }
            }
            addOnCanceledListener {
                continuation.cancel()
            }
        }

    private suspend fun Task<Void>.awaitUnit(): Unit =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener {
                if (continuation.isActive) {
                    continuation.resume(Unit)
                }
            }
            addOnFailureListener { exception ->
                if (continuation.isActive) {
                    continuation.resumeWithException(exception)
                }
            }
            addOnCanceledListener {
                continuation.cancel()
            }
        }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val TRANSIENT_RETRY_DELAY_MS = 400L
        private const val REQUEST_CODE_RECOVERABLE_AUTH = 5201
        private const val CHOOSE_ACCOUNT_PROMPT =
            "Tap \"Choose Google Account\" to select your Google account and retry."
    }
}
