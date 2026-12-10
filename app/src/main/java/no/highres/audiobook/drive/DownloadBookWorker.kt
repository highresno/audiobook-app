package no.highres.audiobook.drive

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.R
import no.highres.audiobook.data.StorageState

/** Brings a freed book back from Drive, resuming partial files and checking each file's MD5. */
class DownloadBookWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AudiobookApp).container
        val books = container.db.books()
        val api = container.drive.api
        val bookId = inputData.getString(DriveSync.KEY_BOOK_ID) ?: return Result.failure()
        val book = books.get(bookId) ?: return Result.success()
        if (book.storage == StorageState.BACKED_UP) return Result.success()

        val title = applicationContext.getString(R.string.downloading_book, book.title)
        runCatching { setForeground(TransferNotification.foregroundInfo(applicationContext, id.hashCode(), title, 0f)) }

        return try {
            val files = books.files(bookId)
            val total = files.sumOf { it.sizeBytes }.coerceAtLeast(1)
            var done = 0L
            for (f in files) {
                val target = File(f.localPath).apply { parentFile?.mkdirs() }
                if (target.length() == f.sizeBytes && Md5.matches(f.md5, Md5.of(target))) {
                    done += f.sizeBytes
                    continue
                }
                if (target.length() > f.sizeBytes) target.delete()
                val driveId = f.driveFileId ?: throw IOException("No Drive copy of ${f.name}")
                api.download(driveId, target) { have ->
                    setProgressAsync(workDataOf(DriveSync.KEY_PROGRESS to (done + have).toFloat() / total))
                }
                if (!Md5.matches(f.md5, Md5.of(target))) {
                    target.delete()
                    throw IOException("Checksum mismatch for ${f.name}")
                }
                done += f.sizeBytes
            }
            books.setStorage(bookId, StorageState.BACKED_UP)
            Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            books.setStorage(bookId, StorageState.FREED)
            Result.failure()
        } catch (_: IOException) {
            if (runAttemptCount >= MAX_ATTEMPTS) {
                books.setStorage(bookId, StorageState.FREED)
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 8
    }
}
