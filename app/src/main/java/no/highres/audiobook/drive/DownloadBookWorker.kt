package no.highres.audiobook.drive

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
import no.highres.audiobook.data.StorageState

/** Brings a freed book back from Drive, resuming partial files and checking each file's MD5. */
class DownloadBookWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { work() }

    private suspend fun work(): Result {
        val container = (applicationContext as AudiobookApp).container
        val books = container.db.books()
        val api = container.drive.api
        val bookId = inputData.getString(DriveSync.KEY_BOOK_ID) ?: return Result.failure()
        val book = books.get(bookId) ?: return Result.success()
        // Only a book still waiting to come back is downloaded: disconnect or a delete since queueing ends it.
        if (book.storage != StorageState.DOWNLOADING || !container.settings.driveNow().connected) {
            return Result.success()
        }

        val title = applicationContext.getString(R.string.downloading_book, book.title)
        TransferNotification.goForeground(this, id.hashCode(), title, TransferNotification.Direction.Download)
        val bar = TransferNotification.Progress(this, id.hashCode(), title, TransferNotification.Direction.Download)
        // A run that brought bytes down is not a failure, even if Android stopped it: every run counts as an attempt.
        var progressed = false
        var lastPercent = -1

        return try {
            val files = books.files(bookId)
            val total = files.sumOf { it.sizeBytes }.coerceAtLeast(1)
            var done = 0L
            for (f in files) {
                val target = File(f.localPath).apply { parentFile?.mkdirs() }
                if (target.length() == f.sizeBytes) {
                    if (Md5.matches(f.md5, Md5.of(target))) {
                        done += f.sizeBytes
                        continue
                    }
                    target.delete()
                }
                if (target.length() > f.sizeBytes) target.delete()
                val driveId = f.driveFileId ?: run {
                    // Retrying can't make a missing Drive copy appear.
                    books.setStorage(bookId, StorageState.FREED)
                    return Result.failure()
                }
                // Drive's copy must still be the one that was backed up, or downloading it is wasted data.
                val remote = api.getFile(driveId)
                if (remote == null || remote.trashed || !Md5.matches(f.md5, remote.md5)) {
                    books.setStorage(bookId, StorageState.FREED)
                    return Result.failure()
                }
                val before = target.length()
                api.download(driveId, target) { have ->
                    if (have > before) progressed = true
                    val fraction = (done + have).toFloat() / total
                    // Only a new whole percent is written, not every 256 KB: WorkManager keeps progress in a database.
                    val percent = (fraction * 100).toInt()
                    if (percent != lastPercent) {
                        lastPercent = percent
                        setProgressAsync(workDataOf(DriveSync.KEY_PROGRESS to fraction))
                    }
                    bar.report(fraction)
                }
                if (!Md5.matches(f.md5, Md5.of(target))) {
                    target.delete()
                    throw ChecksumMismatchException(f.name)
                }
                done += f.sizeBytes
            }
            // Drive disconnected while the last file finished: disconnect already freed the book and deleted
            // its files, so it must not come back as playable with audio that is gone.
            val stillHere = container.settings.driveNow().connected &&
                books.files(bookId).all { File(it.localPath).exists() }
            if (!stillHere) return Result.failure()
            books.setStorage(bookId, StorageState.BACKED_UP)
            Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            books.setStorage(bookId, StorageState.FREED)
            Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (_: ChecksumMismatchException) {
            // A whole file came down and still didn't match: try once more, then stop spending data on it.
            if (runAttemptCount + 1 >= MAX_MISMATCH_ATTEMPTS) {
                books.setStorage(bookId, StorageState.FREED)
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (_: IOException) {
            // A flaky network that keeps moving bytes is retried, but not forever.
            if (runAttemptCount >= MAX_PROGRESS_ATTEMPTS || (runAttemptCount >= MAX_ATTEMPTS && !progressed)) {
                books.setStorage(bookId, StorageState.FREED)
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (_: Exception) {
            books.setStorage(bookId, StorageState.FREED)
            Result.failure()
        }
    }

    /** A downloaded file came out different from the copy that was backed up. */
    private class ChecksumMismatchException(name: String) : IOException("Checksum mismatch for $name")

    private companion object {
        const val MAX_ATTEMPTS = 8

        /** Runs that each moved some bytes, before the book shows its download failed. */
        const val MAX_PROGRESS_ATTEMPTS = 30

        /** A full download that doesn't match is tried this many times in all. */
        const val MAX_MISMATCH_ATTEMPTS = 2
    }
}
