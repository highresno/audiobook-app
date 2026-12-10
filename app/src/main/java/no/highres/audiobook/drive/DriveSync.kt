package no.highres.audiobook.drive

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookFile
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Bookmark
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.settings.AppSettings

/** Progress of a book's upload or download, for tiles and the book page. */
sealed interface TransferState {
    data object None : TransferState

    data object Waiting : TransferState

    data class Running(val fraction: Float) : TransferState
}

/** State of a "Connect Google Drive" attempt, shared by every screen that offers it. */
sealed interface ConnectState {
    data object Idle : ConnectState

    data object Working : ConnectState

    data class Done(val restored: Int) : ConnectState

    data class Failed(val message: String) : ConnectState
}

enum class FreeUpResult { FREED, NOT_BACKED_UP, CHANGED_IN_DRIVE, NEEDS_RECONNECT, OFFLINE }

/** Everything Drive: connecting, queuing uploads and downloads, freeing space, backup and restore of the library. */
class DriveSync(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: AppSettings,
    val auth: DriveAuth,
    private val scope: CoroutineScope
) {
    val api = DriveApi({ auth.token() })
    private val work get() = WorkManager.getInstance(context)
    private val connectLock = Mutex()
    private val _connectState = MutableStateFlow<ConnectState>(ConnectState.Idle)
    val connectState: StateFlow<ConnectState> = _connectState.asStateFlow()

    /**
     * Call after Google granted access. Runs in the app scope so leaving the screen does not cancel it.
     * Books in library.json that this phone does not have are restored before the app is marked connected,
     * so a backup can never overwrite library.json with a smaller library.
     */
    fun finishConnect() {
        if (connectLock.isLocked) return
        _connectState.value = ConnectState.Working
        scope.launch {
            connectLock.withLock {
                _connectState.value = try {
                    ConnectState.Done(connectNow())
                } catch (e: Exception) {
                    ConnectState.Failed(e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    fun connectFailed(message: String) {
        _connectState.value = ConnectState.Failed(message)
    }

    fun connectStarted() {
        _connectState.value = ConnectState.Working
    }

    private suspend fun connectNow(): Int = withContext(Dispatchers.IO) {
        val root = api.findOrCreateFolder(ROOT_FOLDER, null)
        val restored = restoreMissingBooks(root.id)
        settings.setConnected(root.id)
        requeuePending()
        scheduleBackup()
        restored
    }

    /** Queues uploads and downloads that never finished, for example after the app was closed or a failure. */
    suspend fun requeuePending() {
        val drive = settings.driveNow()
        if (!drive.connected) return
        db.books().all().forEach { b ->
            when (b.storage) {
                StorageState.LOCAL, StorageState.UPLOADING -> enqueueUpload(b.id)

                StorageState.DOWNLOADING -> work.enqueueUniqueWork(
                    downloadName(b.id),
                    ExistingWorkPolicy.KEEP,
                    transfer<DownloadBookWorker>(b.id, drive.wifiOnly)
                )

                else -> Unit
            }
        }
    }

    suspend fun enqueueUpload(bookId: String) {
        val s = settings.driveNow()
        if (!s.connected) return
        work.enqueueUniqueWork(
            uploadName(bookId),
            ExistingWorkPolicy.KEEP,
            transfer<UploadBookWorker>(bookId, s.wifiOnly)
        )
    }

    suspend fun enqueueDownload(bookId: String) {
        db.books().setStorage(bookId, StorageState.DOWNLOADING)
        work.enqueueUniqueWork(
            downloadName(bookId),
            ExistingWorkPolicy.KEEP,
            transfer<DownloadBookWorker>(bookId, settings.driveNow().wifiOnly)
        )
    }

    /** Re-queues waiting transfers with the new network rule. */
    suspend fun setWifiOnly(value: Boolean) {
        settings.setWifiOnly(value)
        db.books().all().forEach { b ->
            when (b.storage) {
                StorageState.LOCAL, StorageState.UPLOADING -> work.enqueueUniqueWork(
                    uploadName(b.id),
                    ExistingWorkPolicy.REPLACE,
                    transfer<UploadBookWorker>(b.id, value)
                )

                StorageState.DOWNLOADING -> work.enqueueUniqueWork(
                    downloadName(b.id),
                    ExistingWorkPolicy.REPLACE,
                    transfer<DownloadBookWorker>(b.id, value)
                )

                else -> Unit
            }
        }
    }

    fun cancelTransfers(bookId: String) {
        work.cancelUniqueWork(uploadName(bookId))
        work.cancelUniqueWork(downloadName(bookId))
    }

    /** Writes library.json a few minutes after the last burst of changes. */
    fun scheduleBackup(now: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<LibraryBackupWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(if (now) 0 else BACKUP_DELAY_MIN, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        work.enqueueUniqueWork(
            BACKUP_NAME,
            if (now) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun transferState(bookId: String): Flow<TransferState> =
        work.getWorkInfosForUniqueWorkFlow(uploadName(bookId)).map { pick(it) }

    fun downloadState(bookId: String): Flow<TransferState> =
        work.getWorkInfosForUniqueWorkFlow(downloadName(bookId)).map { pick(it) }

    private fun pick(infos: List<WorkInfo>): TransferState {
        val info = infos.firstOrNull { !it.state.isFinished } ?: return TransferState.None
        return when (info.state) {
            WorkInfo.State.RUNNING -> TransferState.Running(info.progress.getFloat(KEY_PROGRESS, 0f))
            else -> TransferState.Waiting
        }
    }

    /**
     * Deletes the book's audio from the phone, but only after Drive confirms every file with a matching MD5.
     */
    suspend fun freeUp(bookId: String, beforeDelete: suspend () -> Unit): FreeUpResult = withContext(Dispatchers.IO) {
        val book = db.books().get(bookId) ?: return@withContext FreeUpResult.NOT_BACKED_UP
        val files = db.books().files(bookId)
        if (book.storage != StorageState.BACKED_UP || files.isEmpty()) return@withContext FreeUpResult.NOT_BACKED_UP
        try {
            for (f in files) {
                val id = f.driveFileId ?: return@withContext FreeUpResult.NOT_BACKED_UP
                val remote = api.getFile(id)
                if (remote == null || !Md5.matches(f.md5, remote.md5)) {
                    db.books().setStorage(bookId, StorageState.LOCAL)
                    enqueueUpload(bookId)
                    return@withContext FreeUpResult.CHANGED_IN_DRIVE
                }
            }
        } catch (_: DriveAuthException) {
            settings.setNeedsReconnect(true)
            return@withContext FreeUpResult.NEEDS_RECONNECT
        } catch (_: Exception) {
            return@withContext FreeUpResult.OFFLINE
        }
        withContext(Dispatchers.Main) { beforeDelete() }
        db.books().setStorage(bookId, StorageState.FREED)
        files.forEach { File(it.localPath).delete() }
        scheduleBackup()
        FreeUpResult.FREED
    }

    /** Builds what goes into library.json. */
    suspend fun snapshot(): LibrarySnapshot {
        val books = db.books().all()
        return LibrarySnapshot(
            savedAt = System.currentTimeMillis(),
            books = books.map { b ->
                SnapshotBook(
                    id = b.id,
                    title = b.title,
                    author = b.author,
                    series = b.series,
                    seriesIndex = b.seriesIndex,
                    durationMs = b.durationMs,
                    positionMs = b.positionMs,
                    speed = b.speed,
                    skipSilence = b.skipSilence,
                    voiceBoost = b.voiceBoost,
                    status = b.status.name,
                    addedAt = b.addedAt,
                    lastPlayedAt = b.lastPlayedAt,
                    driveFolderId = b.driveFolderId,
                    coverDriveId = b.coverDriveId,
                    sourceKey = b.sourceKey,
                    files = db.books().files(b.id).map {
                        SnapshotFile(it.index, it.name, it.sizeBytes, it.durationMs, it.md5, it.driveFileId)
                    },
                    chapters = db.books().chapters(b.id).map {
                        SnapshotChapter(it.index, it.title, it.startMs, it.endMs, it.fileIndex)
                    },
                    bookmarks = db.bookmarks().forBook(b.id).map {
                        SnapshotBookmark(it.positionMs, it.note, it.createdAt)
                    }
                )
            }
        )
    }

    /** Brings back every book in library.json that this phone does not have, as "In Google Drive only". */
    private suspend fun restoreMissingBooks(rootId: String): Int {
        val file = api.findFile(LIBRARY_FILE, rootId) ?: return 0
        val snapshot = LibrarySnapshotJson.decode(api.downloadText(file.id)) ?: return 0
        val known = db.books().allIds().toSet()
        var count = 0
        for (s in LibrarySnapshotJson.restorable(snapshot).filter { it.id !in known }) {
            val dir = BookImporter.bookDir(context, s.id).apply { mkdirs() }
            val cover = s.coverDriveId?.let { id ->
                runCatching { File(dir, "cover-restored.jpg").apply { writeBytes(api.downloadBytes(id)) } }
                    .getOrNull()?.absolutePath
            }
            val book = Book(
                id = s.id,
                title = s.title,
                author = s.author,
                series = s.series,
                seriesIndex = s.seriesIndex,
                coverPath = cover,
                durationMs = s.durationMs,
                positionMs = s.positionMs,
                speed = s.speed,
                skipSilence = s.skipSilence,
                voiceBoost = s.voiceBoost,
                status = runCatching { BookStatus.valueOf(s.status) }.getOrDefault(BookStatus.NOT_STARTED),
                storage = StorageState.FREED,
                driveFolderId = s.driveFolderId,
                sourceKey = s.sourceKey,
                addedAt = s.addedAt,
                lastPlayedAt = s.lastPlayedAt,
                coverDriveId = s.coverDriveId,
                coverDrivePath = cover
            )
            val files = s.files.map { f ->
                val ext = f.name.substringAfterLast('.', "mp3").lowercase()
                BookFile(
                    bookId = s.id,
                    index = f.index,
                    name = f.name,
                    localPath = File(dir, "%03d.%s".format(f.index, ext)).absolutePath,
                    sizeBytes = f.sizeBytes,
                    durationMs = f.durationMs,
                    md5 = f.md5,
                    driveFileId = f.driveFileId
                )
            }
            val chapters = s.chapters.map { Chapter(s.id, it.index, it.title, it.startMs, it.endMs, it.fileIndex) }
            db.books().insertImported(book, files, chapters)
            db.bookmarks().insertAll(
                s.bookmarks.map {
                    Bookmark(bookId = s.id, positionMs = it.positionMs, note = it.note, createdAt = it.createdAt)
                }
            )
            count++
        }
        return count
    }

    private inline fun <reified W : ListenableWorker> transfer(
        bookId: String,
        wifiOnly: Boolean
    ): OneTimeWorkRequest = OneTimeWorkRequestBuilder<W>()
        .setInputData(workDataOf(KEY_BOOK_ID to bookId))
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true)
                .build()
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()

    companion object {
        const val ROOT_FOLDER = "Lydbøker"
        const val LIBRARY_FILE = "library.json"
        const val KEY_BOOK_ID = "bookId"
        const val KEY_PROGRESS = "progress"
        private const val BACKUP_NAME = "library-backup"
        private const val BACKUP_DELAY_MIN = 3L

        fun uploadName(bookId: String) = "upload-$bookId"

        fun downloadName(bookId: String) = "download-$bookId"

        /** Drive folder for one book: readable name plus a short id so two books never share a folder. */
        fun folderName(book: Book): String {
            val clean = book.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80)
            return "$clean (${book.id.take(6)})"
        }
    }
}
