package no.highres.audiobook.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Result of asking Google for Drive access. */
sealed interface DriveAccess {
    data class Granted(val token: String) : DriveAccess

    /** The user must confirm in a Google dialog. Launch [intent] and pass the result to [DriveAuth.fromIntent]. */
    data class NeedsUser(val intent: PendingIntent) : DriveAccess

    /** [detail] names Google's status (for example "DEVELOPER_ERROR (10)"), shown small under the advice. */
    data class Failed(
        val message: String,
        val kind: ConnectFailure = ConnectFailure.OTHER,
        val detail: String? = null
    ) : DriveAccess
}

/** Why connecting to Drive failed, so the screen can give advice that fits. */
enum class ConnectFailure { CANCELLED, NETWORK, SETUP, UNREADABLE_LIBRARY, OTHER }

/** Gets OAuth access tokens for the drive.file scope through Google Play services. No password ever touches the app. */
class DriveAuth(private val context: Context) {
    private val client get() = Identity.getAuthorizationClient(context)
    private val cache = TokenCache()

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    suspend fun authorize(): DriveAccess = try {
        toAccess(client.authorize(request).await())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failed(e)
    }

    fun fromIntent(data: Intent?): DriveAccess = try {
        toAccess(client.getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        failed(e)
    }

    private fun failed(e: Exception): DriveAccess.Failed {
        Log.w(TAG, "Drive authorization failed", e)
        val status = (e as? ApiException)?.statusCode
        val kind = when (status) {
            CommonStatusCodes.CANCELED -> ConnectFailure.CANCELLED

            CommonStatusCodes.NETWORK_ERROR -> ConnectFailure.NETWORK

            // DEVELOPER_ERROR: no Android OAuth client in Google Cloud matches this app's package and signing key.
            // SIGN_IN_REQUIRED here means Google refused the app for this account (consent screen in Testing).
            CommonStatusCodes.DEVELOPER_ERROR, CommonStatusCodes.SIGN_IN_REQUIRED -> ConnectFailure.SETUP

            else -> if (e is IOException) ConnectFailure.NETWORK else ConnectFailure.OTHER
        }
        val detail = status?.let { "${CommonStatusCodes.getStatusCodeString(it)} ($it)" }
        return DriveAccess.Failed(e.message ?: e.javaClass.simpleName, kind, detail)
    }

    /**
     * A token for background work. Throws [DriveAuthException] when the user has to act, and a plain IOException
     * for temporary problems (no network, Play services busy) so the work is retried instead.
     */
    suspend fun token(): String = cache.get() ?: when (val a = authorize()) {
        is DriveAccess.Granted -> a.token.also { cache.put(it) }
        is DriveAccess.NeedsUser -> throw DriveAuthException()
        is DriveAccess.Failed -> throw IOException("Google sign-in unavailable: ${a.message}")
    }

    /** Forgets the token kept in memory, for example after disconnecting. */
    fun forget() = cache.clear()

    /** Drops a token Google rejected, so the next [token] call gets a fresh one instead of the cached one. */
    suspend fun invalidate(token: String) {
        cache.clear()
        withContext(Dispatchers.IO) { runCatching { GoogleAuthUtil.clearToken(context, token) } }
    }

    private fun toAccess(result: AuthorizationResult): DriveAccess {
        val pending = result.pendingIntent
        val token = result.accessToken
        return when {
            result.hasResolution() && pending != null -> DriveAccess.NeedsUser(pending)
            token != null -> DriveAccess.Granted(token)
            else -> DriveAccess.Failed("No access token")
        }
    }

    companion object {
        private const val TAG = "DriveAuth"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
