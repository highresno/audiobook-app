package no.highres.audiobook.net

import java.io.IOException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * One OkHttp base for the whole app. Each user (Drive, podcasts, book details, updates) takes its own timeouts with
 * `newBuilder()`, but they all share one connection pool and one set of threads instead of five.
 */
object Http {
    val base: OkHttpClient by lazy { OkHttpClient() }
}

/**
 * Runs the call and gives up on it as soon as the coroutine is cancelled, for example when the screen that asked
 * goes away or WorkManager stops the job. A plain `execute()` would keep the thread waiting until a timeout.
 */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, value, _ -> value.close() }
            }
        }
    )
}
