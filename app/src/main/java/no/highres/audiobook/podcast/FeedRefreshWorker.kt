package no.highres.audiobook.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import no.highres.audiobook.AudiobookApp

/** Checks every followed podcast for new episodes in the background. */
class FeedRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as AudiobookApp).container.podcasts.refreshAll()
        return Result.success()
    }
}
