package no.highres.audiobook.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.R
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.drive.TransferNotification

/** Downloads one episode to the phone, resuming a partial file when the server allows it. */
class EpisodeDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { work() }

    private suspend fun work(): Result {
        val dao = (applicationContext as AudiobookApp).container.db.podcasts()
        val id = inputData.getString(Podcasts.KEY_EPISODE_ID) ?: return Result.failure()
        val e = dao.episode(id) ?: return Result.success()
        if (e.download == DownloadState.DONE || e.download == DownloadState.NONE) return Result.success()

        val title = applicationContext.getString(R.string.downloading_episode, e.title)
        TransferNotification.goForeground(this, id.hashCode(), title, TransferNotification.Direction.Download)
        val bar = TransferNotification.Progress(this, id.hashCode(), title, TransferNotification.Direction.Download)

        val ext = extension(e.audioUrl, e.mimeType)
        val target = File(Podcasts.podcastDir(applicationContext, e.podcastId), "${e.id}.$ext")
        val part = File(target.path + ".part").apply { parentFile?.mkdirs() }
        val metaFile = File(target.path + ".meta")
        return try {
            dao.setDownload(id, DownloadState.DOWNLOADING, null)
            val podcasts = (applicationContext as AudiobookApp).container.podcasts
            EpisodeFetch(podcasts.http, Podcasts.USER_AGENT).download(e.audioUrl, part, metaFile) { f ->
                // Only a new whole percent arrives here: WorkManager keeps progress in a database.
                setProgressAsync(workDataOf(Podcasts.KEY_PROGRESS to f))
                bar.report(f)
            }
            target.delete()
            if (!part.renameTo(target)) throw IOException("Could not keep the episode")
            // Removed while downloading (Remove download sets NONE): don't resurrect it.
            val now = dao.episode(id)?.download
            if (now == null || now == DownloadState.NONE) {
                target.delete()
                metaFile.delete()
                return Result.success()
            }
            metaFile.delete()
            dao.setDownload(id, DownloadState.DONE, target.absolutePath)
            Result.success()
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: IOException) {
            // Cancelled (Remove download, unfollow): closing the connection lands here too. Leave the episode
            // as the canceller set it, or it would come back as queued and download again on the next start.
            if (isStopped) return Result.failure()
            if (runAttemptCount >= MAX_ATTEMPTS) {
                part.delete()
                metaFile.delete()
                dao.setDownload(id, DownloadState.NONE, null)
                Result.failure()
            } else {
                dao.setDownload(id, DownloadState.QUEUED, null)
                Result.retry()
            }
        } catch (_: Exception) {
            part.delete()
            metaFile.delete()
            dao.setDownload(id, DownloadState.NONE, null)
            Result.failure()
        }
    }

    private fun extension(url: String, mime: String?): String {
        val fromUrl = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (fromUrl in setOf("mp3", "m4a", "aac", "mp4", "ogg", "opus", "wav")) return fromUrl
        return when {
            mime?.contains("mp4") == true || mime?.contains("m4a") == true -> "m4a"
            mime?.contains("ogg") == true -> "ogg"
            else -> "mp3"
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 6
    }
}
