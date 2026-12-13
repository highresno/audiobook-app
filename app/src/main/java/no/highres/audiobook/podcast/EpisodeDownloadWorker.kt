package no.highres.audiobook.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.R
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.drive.TransferNotification
import okhttp3.Request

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
            download(e.audioUrl, part, metaFile, bar)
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

    /**
     * Fills [part] with the whole episode. A part file is only continued when the server proves it is the same
     * file (same address, If-Range on its ETag or date, a Content-Range that starts where the file stops);
     * otherwise it starts over. A body without a length is checked by asking for what would follow it.
     */
    private suspend fun download(url: String, part: File, metaFile: File, bar: TransferNotification.Progress) {
        val podcasts = (applicationContext as AudiobookApp).container.podcasts
        var verifying = false
        var restarts = 0
        repeat(MAX_ROUNDS) {
            var meta = PartMeta.read(metaFile)
            val have = part.length()
            val range = PartialDownload.resumeHeaders(meta, url, have)
            if (range == null) {
                // Can't be continued safely: start from the first byte.
                part.delete()
                meta = null
                if (verifying) return // Nothing proves more could follow; what arrived is all there is.
            }
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", Podcasts.USER_AGENT)
                .apply { range?.forEach { (k, v) -> header(k, v) } }
                .build()
            val asked = range != null
            val haveNow = if (asked) have else 0L
            var finished = false
            podcasts.http.newCall(request).execute().use { r ->
                val outcome = PartialDownload.outcome(
                    r.code,
                    asked,
                    haveNow,
                    meta,
                    r.header("Content-Range"),
                    verifying
                ) ?: throw IOException("HTTP ${r.code}")
                when (outcome) {
                    PartOutcome.COMPLETE -> {
                        finished = true
                        return@use
                    }

                    PartOutcome.RESTART -> {
                        part.delete()
                        metaFile.delete()
                        if (++restarts > 1) throw IOException("The server's file keeps changing")
                        verifying = false
                        return@use
                    }

                    PartOutcome.REPLACE -> {
                        val length = r.body.contentLength()
                        val fresh = PartMeta(
                            url,
                            r.header("ETag"),
                            r.header("Last-Modified"),
                            if (length >
                                0
                            ) {
                                length
                            } else {
                                -1
                            }
                        )
                        meta = fresh
                        metaFile.writeText(fresh.encode())
                    }

                    PartOutcome.APPEND -> Unit
                }
                val append = outcome == PartOutcome.APPEND
                val rangeTotal = PartialDownload.contentRange(r.header("Content-Range"))?.second
                val total = when {
                    append -> rangeTotal ?: meta?.total?.takeIf { it > 0 } ?: -1L
                    else -> meta?.total ?: -1L
                }
                var done = if (append) haveNow else 0L
                var lastPercent = -1
                r.body.byteStream().use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(BUFFER)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                // Only a new whole percent is written: WorkManager keeps progress in a database.
                                val percent = (done * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    val f = done.toFloat() / total
                                    setProgressAsync(workDataOf(Podcasts.KEY_PROGRESS to f))
                                    bar.report(f)
                                }
                            }
                        }
                    }
                }
                if (total > 0) {
                    if (done < total) throw IOException("Download cut short")
                    finished = true
                } else {
                    // No length given: a cut-off body looks like a finished one. Ask once for what would follow.
                    verifying = true
                }
            }
            if (finished) return
        }
        // Still unproven after several rounds: keep what arrived rather than loop.
        if (!verifying) throw IOException("Download did not finish")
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
        const val BUFFER = 64 * 1024
        const val MAX_ROUNDS = 4
    }
}
