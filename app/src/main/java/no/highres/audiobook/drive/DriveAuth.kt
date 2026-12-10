package no.highres.audiobook.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import java.io.IOException
import kotlinx.coroutines.tasks.await

/** Result of asking Google for Drive access. */
sealed interface DriveAccess {
    data class Granted(val token: String) : DriveAccess

    /** The user must confirm in a Google dialog. Launch [intent] and pass the result to [DriveAuth.fromIntent]. */
    data class NeedsUser(val intent: PendingIntent) : DriveAccess

    data class Failed(val message: String) : DriveAccess
}

/** Gets OAuth access tokens for the drive.file scope through Google Play services. No password ever touches the app. */
class DriveAuth(private val context: Context) {
    private val client get() = Identity.getAuthorizationClient(context)

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    suspend fun authorize(): DriveAccess = try {
        toAccess(client.authorize(request).await())
    } catch (e: Exception) {
        DriveAccess.Failed(e.message ?: e.javaClass.simpleName)
    }

    fun fromIntent(data: Intent?): DriveAccess = try {
        toAccess(client.getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        DriveAccess.Failed(e.message ?: e.javaClass.simpleName)
    }

    /**
     * A token for background work. Throws [DriveAuthException] when the user has to act, and a plain IOException
     * for temporary problems (no network, Play services busy) so the work is retried instead.
     */
    suspend fun token(): String = when (val a = authorize()) {
        is DriveAccess.Granted -> a.token
        is DriveAccess.NeedsUser -> throw DriveAuthException()
        is DriveAccess.Failed -> throw IOException("Google sign-in unavailable: ${a.message}")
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
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
