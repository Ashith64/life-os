package app.lifeos.sync

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.lifeos.core.prefs.UserPreferencesRepository
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface DriveAuthState {
    data class Authorized(val accessToken: String) : DriveAuthState
    data class ResolutionRequired(val pendingIntent: PendingIntent) : DriveAuthState
    data class Error(val message: String) : DriveAuthState
}

/**
 * Manages Google Drive authorization via Google Identity Services [AuthorizationClient]
 * using only the non-sensitive `drive.file` scope.
 *
 * Security invariants:
 * - Never logs access tokens, account emails, or personal data.
 * - On HTTP 401 from Drive REST API, [clearAndReauthorize] clears the stale cached token
 *   via [AuthorizationClient.clearToken] before retrying [authorize] once.
 */
@Singleton
class DriveAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository
) {

    private val authorizationClient: AuthorizationClient by lazy {
        Identity.getAuthorizationClient(context)
    }

    private val requestedScopes: List<Scope> = listOf(Scope(DRIVE_FILE_SCOPE))

    /**
     * Attempts authorization via [AuthorizationClient.authorize].
     * Returns [DriveAuthState.Authorized] when a valid token is immediately available,
     * [DriveAuthState.ResolutionRequired] when user consent is needed, or [DriveAuthState.Error].
     */
    suspend fun authorize(): DriveAuthState {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(requestedScopes)
                .build()
            val result = authorizationClient.authorize(request).awaitResult()
            mapAuthorizationResult(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            DriveAuthState.Error("Drive authorization failed (status ${e.statusCode}).")
        } catch (e: Exception) {
            DriveAuthState.Error(e.message ?: "Drive authorization failed.")
        }
    }

    /**
     * Parses the activity result returned after launching [DriveAuthState.ResolutionRequired.pendingIntent].
     */
    fun parseConsentResult(resultCode: Int, data: Intent?): DriveAuthState {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return DriveAuthState.Error("Google Drive authorization was cancelled.")
        }
        return try {
            val result = authorizationClient.getAuthorizationResultFromIntent(data)
            val accessToken = result.accessToken
            if (!accessToken.isNullOrBlank()) {
                DriveAuthState.Authorized(accessToken)
            } else {
                DriveAuthState.Error("Google Drive did not return an access token.")
            }
        } catch (e: ApiException) {
            DriveAuthState.Error("Drive consent failed (status ${e.statusCode}).")
        } catch (e: Exception) {
            DriveAuthState.Error(e.message ?: "Unable to read Drive authorization result.")
        }
    }

    /**
     * Clears [staleToken] from the local GIS token cache and retries [authorize] once.
     * Used by the Drive REST client on HTTP 401 responses.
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
                // Proceed to re-authorize even if local token clearing failed.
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
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(requestedScopes)
                .build()
            val result = authorizationClient.authorize(request).awaitResult()

            result.accessToken?.takeIf { it.isNotBlank() }?.let { token ->
                val clearRequest = ClearTokenRequest.builder()
                    .setToken(token)
                    .build()
                authorizationClient.clearToken(clearRequest).awaitUnit()
            }

            @Suppress("DEPRECATION")
            val account = result.toGoogleSignInAccount()?.account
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
            preferencesRepository.clearDriveState()
        }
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
    }
}
