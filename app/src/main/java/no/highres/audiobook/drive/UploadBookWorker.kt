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
import no.highres.audiobook.data.BookDao
import no.highres.audiobook.data.StorageState

/**
 * Uploads one book's audio to its folder in Lydbøker, resuming interrupted uploads, then verifies every file's
 * MD5 against Drive before marking the book as backed up.
 */
class UploadBookWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { work() }

    private suspend fun work(): Result {
        val container = (applicationContext as AudiobookApp).container
        val books = container.db.books()
        val sync = container.drive
        val api = sync.api
        val bookId = inputData.getString(DriveSync.KEY_BOOK_ID) ?: return Result.failure()
        val settings = container.settings.driveNow()
        if (!settings.connected || settings.rootFolderId == null) return Result.success()
        val book = books.get(bookId) ?: return Result.success()
        if (book.storage == StorageState.BACKED_UP || book.storage == StorageState.FREED) return Result.success()

        val title = applicationContext.getString(R.string.uploading_book, book.title)
        TransferNotification.goForeground(this, id.hashCode(), title, TransferNotification.Direction.Upload)
        val bar = TransferNotification.Progress(this, id.hashCode(), title, TransferNotification.Direction.Upload)
        // A run that moved bytes is not a failure, even if Android stopped it: big books on slow uplinks take
        // several runs, and every run counts as an attempt.
        var progressed = false
        var lastPercent = -1

        return try {
            books.setStorage(bookId, StorageState.UPLOADING)
            // The user may have deleted or trashed the folders in Drive: make them again.
            val root = api.getFile(settings.rootFolderId)?.id
                ?: api.findOrCreateFolder(DriveSync.ROOT_FOLDER, null).id.also {
                    container.settings.replaceRootFolderIfConnected(it)
                }
            val folder = book.driveFolderId?.let { api.getFile(it)?.id }
                ?: api.findOrCreateFolder(DriveSync.folderName(book), root).id
                    .also { books.setDriveFolder(bookId, it) }
            val files = books.files(bookId)
            val total = files.sumOf { it.sizeBytes }.coerceAtLeast(1)
            var done = 0L
            for (f in files) {
                if (books.get(bookId) == null) return Result.success()
                val local = File(f.localPath)
                val md5 = f.md5 ?: Md5.of(local).also { books.setFileMd5(bookId, f.index, it) }
                val existing = f.driveFileId?.let { api.getFile(it) }
                if (existing != null && Md5.matches(md5, existing.md5)) {
                    done += f.sizeBytes
                    continue
                }
                val mime = mimeFor(local)
                var uploaded: DriveFile? = null
                for (attempt in 0..1) {
                    val session = (if (attempt == 0) f.uploadSessionUri else null)
                        ?: api.startUpload(f.name, folder, mime, local.length())
                            .also { books.setUploadSession(bookId, f.index, it) }
                    uploaded = api.upload(session, local, mime) { sent ->
                        if (sent > 0) progressed = true
                        val fraction = (done + sent).toFloat() / total
                        // Only a new whole percent is written, not every 256 KB: WorkManager keeps progress in a database.
                        val percent = (fraction * 100).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            setProgressAsync(workDataOf(DriveSync.KEY_PROGRESS to fraction))
                        }
                        bar.report(fraction)
                    }
                    if (uploaded != null) break
                    books.setUploadSession(bookId, f.index, null)
                }
                val result = uploaded ?: throw IOException("Upload session could not be started")
                if (!Md5.matches(md5, result.md5)) {
                    // The saved checksum may be stale (the file changed since): check the file itself again.
                    val fresh = Md5.of(local).also { books.setFileMd5(bookId, f.index, it) }
                    if (!Md5.matches(fresh, result.md5)) {
                        books.setUploadSession(bookId, f.index, null)
                        throw ChecksumMismatchException(f.name)
                    }
                }
                books.setFileDriveId(bookId, f.index, result.id)
                done += f.sizeBytes
                setProgress(workDataOf(DriveSync.KEY_PROGRESS to done.toFloat() / total))
            }
            books.setStorage(bookId, StorageState.BACKED_UP)
            // Drive took a whole book: whatever was full or refused before is fixed now.
            if (settings.problem != null) container.settings.setDriveProblem(null)
            sync.scheduleBackup()
            Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            books.setStorage(bookId, StorageState.LOCAL)
            Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (_: ChecksumMismatchException) {
            // The whole file went up and still came out different: try once more, then stop spending data on it.
            if (runAttemptCount + 1 >= MAX_MISMATCH_ATTEMPTS) {
                books.setStorage(bookId, StorageState.UPLOAD_FAILED)
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (e: DriveApi.HttpException) {
            val problem = e.problem
            if (problem != null) {
                // Drive is full or refuses access: retrying spends data and changes nothing. The book page and
                // the You tab say what to do, and Retry starts again.
                container.settings.setDriveProblem(problem)
                books.setStorage(bookId, StorageState.UPLOAD_FAILED)
                Result.failure()
            } else {
                retryOrFail(books, bookId, progressed)
            }
        } catch (_: IOException) {
            retryOrFail(books, bookId, progressed)
        } catch (_: Exception) {
            // Unexpected answer from Drive. The book stays on the phone and shows "Upload failed – Retry".
            books.setStorage(bookId, StorageState.UPLOAD_FAILED)
            Result.failure()
        }
    }

    /**
     * A network or server error. Runs that moved bytes keep going (big books on slow uplinks take several runs),
     * but not forever: after [MAX_PROGRESS_ATTEMPTS] runs the book shows "Upload failed – Retry".
     */
    private suspend fun retryOrFail(books: BookDao, bookId: String, progressed: Boolean): Result {
        val giveUp = runAttemptCount >= MAX_PROGRESS_ATTEMPTS || (runAttemptCount >= MAX_ATTEMPTS && !progressed)
        return if (giveUp) {
            books.setStorage(bookId, StorageState.UPLOAD_FAILED)
            Result.failure()
        } else {
            Result.retry()
        }
    }

    /** Drive's copy of a file came out different from the phone's, after the whole file was sent. */
    private class ChecksumMismatchException(name: String) : IOException("Checksum mismatch for $name")

    companion object {
        private const val MAX_ATTEMPTS = 8

        /** Runs that moved bytes still end after this many, about a day of WorkManager's backoff. */
        private const val MAX_PROGRESS_ATTEMPTS = 30

        /** A full upload that doesn't match is tried this many times in all. */
        private const val MAX_MISMATCH_ATTEMPTS = 2

        fun mimeFor(file: File): String = when (file.extension.lowercase()) {
            "m4b", "m4a", "mp4" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            else -> "application/octet-stream"
        }
    }
}
