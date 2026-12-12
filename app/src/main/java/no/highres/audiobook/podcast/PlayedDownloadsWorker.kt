package no.highres.audiobook.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import no.highres.audiobook.AudiobookApp

/** Once a day, removes the downloads of episodes played long enough ago (You tab, "Remove played downloads"). */
class PlayedDownloadsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AudiobookApp).container
        val days = container.settings.removePlayedAfterDays.first()
        if (days <= 0) return Result.success()
        val candidates = container.db.podcasts().downloaded().map { e ->
            PlayedDownloads.Candidate(
                id = e.id,
                played = e.played,
                lastPlayedAt = e.lastPlayedAt,
                fileWrittenAt = e.localPath?.let { File(it).lastModified() } ?: 0L
            )
        }
        // The item the player shows (the last one played) keeps its file.
        val keep = container.listening.lastPlayableId()
        PlayedDownloads.toRemove(candidates, days, System.currentTimeMillis(), keep).forEach {
            container.podcasts.removeDownload(it)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "played-downloads-cleanup"

        /** Daily while the setting is on; cancelled when it is turned off. */
        fun schedule(context: Context, days: Int) {
            val work = WorkManager.getInstance(context)
            if (days <= 0) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<PlayedDownloadsWorker>(1, TimeUnit.DAYS).build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
