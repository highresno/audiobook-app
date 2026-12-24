package no.highres.audiobook.drive

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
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
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
import no.highres.audiobook.data.ImageShrink
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.importer.BookImporter
import no.highres.audiobook.podcast.PendingFavourites
import no.highres.audiobook.podcast.PendingListening
import no.highres.audiobook.podcast.Podcasts
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.settings.PlaybackPrefs
import no.highres.audiobook.settings.ThemeMode

/** Progress of a book's upload or download, for tiles and the book page. */
sealed interface TransferState {
    data object None : TransferState

    data object Waiting : TransferState

    /** Waiting to try again after a failed try (a server error, a dropped connection), not for Wi-Fi. */
    data object Retrying : TransferState

    data class Running(val fraction: Float) : TransferState
}

/** Not moving and not backing off after an error: what "Waiting for Wi-Fi" may describe. */
fun TransferState.waitsForNetwork(): Boolean = this !is TransferState.Running && this !is TransferState.Retrying

/** State of a "Connect Google Drive" attempt, shared by every screen that offers it. */
sealed interface ConnectState {
    data object Idle : ConnectState

    data object Working : ConnectState

    data class Done(val restored: Int) : ConnectState

    /** [detail] is Google's own reason (a status name and code), shown small so a setup problem can be traced. */
    data class Failed(val reason: ConnectFailure, val detail: String? = null) : ConnectState
}

/** library.json exists in Drive but this version of the app cannot read it. */
class UnreadableLibraryException : IllegalStateException("library.json in Google Drive could not be read")

enum class FreeUpResult {
    FREED,
    NOT_BACKED_UP,
    CHANGED_ON_PHONE,
    CHANGED_IN_DRIVE,
    NEEDS_RECONNECT,
    OFFLINE,
    DRIVE_ERROR,

    /** The listener took the book up again while Drive was checked, so it stays. */
    IN_USE
}

/** Everything Drive: connecting, queuing uploads and downloads, freeing space, backup and restore of the library. */
class DriveSync(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: AppSettings,
    val auth: DriveAuth,
    private val scope: CoroutineScope
) {
    val api = DriveApi(token = { auth.token() }, invalidate = { auth.invalidate(it) })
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
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Connecting to Drive failed", e)
                    ConnectState.Failed(
                        when {
                            e is UnreadableLibraryException -> ConnectFailure.UNREADABLE_LIBRARY

                            e is DriveAuthException -> ConnectFailure.SETUP

                            // The Drive API is not turned on in the app's Google Cloud project.
                            e is DriveApi.HttpException && e.apiDisabled -> ConnectFailure.SETUP

                            e is IOException -> ConnectFailure.NETWORK

                            else -> ConnectFailure.OTHER
                        },
                        detail = (e as? DriveApi.HttpException)?.let { "Drive ${it.code}" }
                    )
                }
            }
        }
    }

    fun connectFailed(reason: ConnectFailure, detail: String? = null) {
        _connectState.value = ConnectState.Failed(reason, detail)
    }

    fun connectStarted() {
        _connectState.value = ConnectState.Working
    }

    private suspend fun connectNow(): Int = withContext(Dispatchers.IO) {
        val before = settings.driveNow()
        val root = api.findOrCreateFolder(ROOT_FOLDER, null)
        // An unreadable library.json must never be replaced by this phone's library: stop the connect.
        val snapshot = readLibrary(root.id)
        // Restore only the first time this install connects. A reconnect after the sign-in expired must not bring
        // back books and podcasts deleted meanwhile: from then on this phone's library is the one that counts.
        // A second marker outside the settings file: if that file is ever damaged and starts over empty, a reconnect
        // must still not be taken for a first connect.
        val marker = File(context.filesDir, RESTORED_MARKER)
        val firstConnect = !before.libraryRestored && before.rootFolderId == null && !marker.exists()
        val restored = if (firstConnect && snapshot != null) restoreMissing(LibrarySnapshotJson.live(snapshot)) else 0
        settings.setConnected(root.id)
        runCatching { marker.createNewFile() }
        requeuePending()
        scheduleBackup()
        restored
    }

    /** Queues uploads and downloads that never finished, for example after the app was closed or a failure. */
    suspend fun requeuePending() {
        val drive = settings.driveNow()
        // Installs that connected before the marker existed get it now.
        if (drive.libraryRestored) {
            withContext(Dispatchers.IO) { runCatching { File(context.filesDir, RESTORED_MARKER).createNewFile() } }
        }
        if (!drive.connected) return
        db.books().all().forEach { b ->
            when (b.storage) {
                // A failed upload waits for Retry on the book page; starting it again on every app start would
                // flip the tile between "Upload failed" and "Uploading" and spend data on an error that stays.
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

    /** "Retry" after an upload gave up: starts over with a fresh attempt count. */
    suspend fun retryUpload(bookId: String) {
        val s = settings.driveNow()
        if (!s.connected) return
        // The listener says the cause is fixed (space freed in Drive); a new refusal sets it again.
        if (s.problem != null) settings.setDriveProblem(null)
        db.books().setStorage(bookId, StorageState.LOCAL)
        work.enqueueUniqueWork(
            uploadName(bookId),
            ExistingWorkPolicy.REPLACE,
            transfer<UploadBookWorker>(bookId, s.wifiOnly)
        )
    }

    /** "Retry" in the You tab after Drive was full: every book that gave up is tried again. */
    suspend fun retryFailedUploads() {
        settings.setDriveProblem(null)
        db.books().all().filter { it.storage == StorageState.UPLOAD_FAILED }.forEach { retryUpload(it.id) }
        scheduleBackup(now = true)
    }

    suspend fun enqueueDownload(bookId: String) {
        db.books().setStorage(bookId, StorageState.DOWNLOADING)
        work.enqueueUniqueWork(
            downloadName(bookId),
            ExistingWorkPolicy.KEEP,
            transfer<DownloadBookWorker>(bookId, settings.driveNow().wifiOnly)
        )
    }

    /** "Use mobile data" on a book waiting for Wi-Fi: this one download may use any network. */
    suspend fun downloadOnMobileData(bookId: String) {
        if (db.books().get(bookId)?.storage != StorageState.DOWNLOADING) return
        work.enqueueUniqueWork(
            downloadName(bookId),
            ExistingWorkPolicy.REPLACE,
            transfer<DownloadBookWorker>(bookId, false)
        )
    }

    /** Re-queues waiting transfers with the new network rule. */
    suspend fun setWifiOnly(value: Boolean) {
        settings.setWifiOnly(value)
        // Without Drive nothing is waiting to move; queuing uploads now would only fail.
        if (!settings.driveNow().connected) return
        db.books().all().forEach { b ->
            when (b.storage) {
                // An upload that gave up waits for Retry; a new network rule is no reason to try it again.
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

    /**
     * Stops using Google Drive on this phone. Nothing in Drive is deleted, and connecting again later never
     * restores books deleted meanwhile (only an install's first connect restores). Transfers stop: an upload
     * that was running starts over after the next connect, a download waits for it.
     */
    suspend fun disconnect() {
        work.cancelUniqueWork(BACKUP_NAME)
        db.books().all().forEach { b ->
            cancelTransfers(b.id)
            when (b.storage) {
                StorageState.UPLOADING -> db.books().setStorage(b.id, StorageState.LOCAL)

                StorageState.DOWNLOADING -> {
                    db.books().setStorage(b.id, StorageState.FREED)
                    // Half-downloaded files would only take space until the next download, which starts over.
                    // The book's audio is safe in Drive: it was freed from this phone before.
                    withContext(Dispatchers.IO) {
                        db.books().files(b.id).forEach { f -> runCatching { File(f.localPath).delete() } }
                    }
                }

                else -> Unit
            }
        }
        settings.disconnect()
        auth.forget()
        _connectState.value = ConnectState.Idle
    }

    fun cancelTransfers(bookId: String) {
        work.cancelUniqueWork(uploadName(bookId))
        work.cancelUniqueWork(downloadName(bookId))
    }

    /** True once a follow-up backup is queued behind the running one; the next run clears it. */
    private val followUpQueued = AtomicBoolean(false)
    private val scheduleLock = Mutex()

    /** Called by the backup as it starts: a change from now on needs a follow-up run again. */
    fun onBackupStarted() {
        followUpQueued.set(false)
    }

    /**
     * Writes library.json a few minutes after the last burst of changes. A change never waits behind a retry:
     * a backup sleeping in its backoff is replaced, and a running one gets one follow-up queued after it.
     */
    fun scheduleBackup(now: Boolean = false) {
        scope.launch {
            scheduleLock.withLock {
                val infos = work.getWorkInfosForUniqueWorkFlow(BACKUP_NAME).first().filter { !it.state.isFinished }
                val existing = when {
                    infos.any { it.state == WorkInfo.State.RUNNING } -> BackupWork.RUNNING

                    infos.any {
                        it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0
                    } -> BackupWork.BACKING_OFF

                    infos.isNotEmpty() -> BackupWork.WAITING

                    else -> BackupWork.NONE
                }
                val policy = BackupSchedule.policy(existing, now, followUpQueued.get()) ?: return@withLock
                if (policy == BackupEnqueue.APPEND) followUpQueued.set(true)
                val request = OneTimeWorkRequestBuilder<LibraryBackupWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(if (now) 0 else BACKUP_DELAY_MIN, TimeUnit.MINUTES)
                    // A short, steady backoff: an offline phone tries again within minutes, never hours.
                    .setBackoffCriteria(BackoffPolicy.LINEAR, BACKUP_BACKOFF_MIN, TimeUnit.MINUTES)
                    .build()
                val workPolicy = when (policy) {
                    BackupEnqueue.KEEP -> ExistingWorkPolicy.KEEP
                    BackupEnqueue.REPLACE -> ExistingWorkPolicy.REPLACE
                    BackupEnqueue.APPEND -> ExistingWorkPolicy.APPEND_OR_REPLACE
                }
                work.enqueueUniqueWork(BACKUP_NAME, workPolicy, request)
            }
        }
    }

    /** True while library.json is being written. */
    fun backupRunning(): Flow<Boolean> =
        work.getWorkInfosForUniqueWorkFlow(BACKUP_NAME).map { infos ->
            infos.any { it.state == WorkInfo.State.RUNNING }
        }

    fun transferState(bookId: String): Flow<TransferState> =
        work.getWorkInfosForUniqueWorkFlow(uploadName(bookId)).map { pick(it) }

    fun downloadState(bookId: String): Flow<TransferState> =
        work.getWorkInfosForUniqueWorkFlow(downloadName(bookId)).map { pick(it) }

    /** True when the last try to bring this book back from Drive gave up, so the book page can say so. */
    fun downloadFailed(bookId: String): Flow<Boolean> =
        work.getWorkInfosForUniqueWorkFlow(downloadName(bookId)).map { infos ->
            infos.none { !it.state.isFinished } && infos.any { it.state == WorkInfo.State.FAILED }
        }

    private fun pick(infos: List<WorkInfo>): TransferState {
        val info = infos.firstOrNull { !it.state.isFinished } ?: return TransferState.None
        return when {
            info.state == WorkInfo.State.RUNNING -> TransferState.Running(info.progress.getFloat(KEY_PROGRESS, 0f))
            info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount > 0 -> TransferState.Retrying
            else -> TransferState.Waiting
        }
    }

    /**
     * Deletes the book's audio from the phone, but only after Drive confirms every file with a matching MD5.
     * [stillWanted] is asked last, as the check takes a while for a large book.
     */
    suspend fun freeUp(
        bookId: String,
        stillWanted: suspend () -> Boolean = { true },
        beforeDelete: suspend () -> Unit
    ): FreeUpResult = withContext(Dispatchers.IO) {
        val book = db.books().get(bookId) ?: return@withContext FreeUpResult.NOT_BACKED_UP
        val files = db.books().files(bookId)
        if (book.storage != StorageState.BACKED_UP || files.isEmpty()) return@withContext FreeUpResult.NOT_BACKED_UP
        try {
            for (f in files) {
                val id = f.driveFileId ?: return@withContext FreeUpResult.NOT_BACKED_UP
                val remote = api.getFile(id)
                // The phone's file is hashed again now, so the copy in Drive is checked against what is really
                // about to be deleted, not only against what was uploaded.
                // A file already gone from the phone has nothing left to lose: the uploaded checksum stands in.
                val local = File(f.localPath)
                val localMd5 = if (local.exists()) Md5.of(local) else f.md5
                if (FreeUpCheck.changedOnPhone(f.md5, localMd5)) {
                    // The phone's file changed since it was uploaded. The stored checksum is replaced first, or the
                    // upload would match the old Drive copy against it and skip the file, and this would loop.
                    db.books().setFileMd5(bookId, f.index, localMd5!!)
                    db.books().setStorage(bookId, StorageState.LOCAL)
                    enqueueUpload(bookId)
                    return@withContext FreeUpResult.CHANGED_ON_PHONE
                }
                if (!FreeUpCheck.copyMatches(remote, f.sizeBytes, localMd5)) {
                    db.books().setStorage(bookId, StorageState.LOCAL)
                    enqueueUpload(bookId)
                    return@withContext FreeUpResult.CHANGED_IN_DRIVE
                }
            }
        } catch (_: DriveAuthException) {
            settings.setNeedsReconnect(true)
            return@withContext FreeUpResult.NEEDS_RECONNECT
        } catch (e: CancellationException) {
            throw e
        } catch (_: DriveApi.HttpException) {
            // Drive answered, but with an error: not the same as having no connection.
            return@withContext FreeUpResult.DRIVE_ERROR
        } catch (_: Exception) {
            return@withContext FreeUpResult.OFFLINE
        }
        if (!stillWanted()) return@withContext FreeUpResult.IN_USE
        // Marked freed first, so nothing can load the book any more, then the player lets go of it.
        db.books().setStorage(bookId, StorageState.FREED)
        withContext(Dispatchers.Main) { beforeDelete() }
        files.forEach { File(it.localPath).delete() }
        scheduleBackup()
        FreeUpResult.FREED
    }

    /** Books from library.json that could not be restored (see [restoreMissing]). */
    private val carriedBooks = CarriedBooks(File(context.filesDir, "drive/carried-books.json"))

    /**
     * A random id for this install, kept in filesDir. library.json records it, so a backup can tell when another
     * phone (for example the old one during a phone switch) wrote the file last.
     */
    suspend fun installId(): String = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, INSTALL_ID_FILE)
        file.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            ?: java.util.UUID.randomUUID().toString().also {
                file.parentFile?.mkdirs()
                file.writeText(it)
            }
    }

    /** Books deleted and podcasts unsubscribed here, so a merge with another phone never brings them back. */
    private val removals = Removals.of(context.filesDir)

    /**
     * The removals still worth writing: not too old, and not about something that is back on the phone (the same
     * book imported again, or the podcast followed again).
     */
    private fun liveRemovals(snapshot: LibrarySnapshot): List<SnapshotRemoval> {
        val bookIds = snapshot.books.map { it.id }.toSet()
        val bookKeys = snapshot.books.map { it.sourceKey }.filter { it.isNotEmpty() }.toSet()
        val podcastIds = snapshot.podcasts.map { it.id }.toSet()
        val feeds = snapshot.podcasts.map { it.feedUrl }.toSet()
        // One locked step: a delete that lands while this runs keeps its removal.
        return removals.update { loaded ->
            Removals.prune(loaded, snapshot.savedAt).filter { r ->
                when (r.kind) {
                    SnapshotRemoval.BOOK -> r.id !in bookIds && (r.key.isEmpty() || r.key !in bookKeys)
                    SnapshotRemoval.PODCAST -> r.id !in podcastIds && r.key !in feeds
                    else -> false
                }
            }
        }
    }

    /** Builds what goes into library.json. */
    suspend fun snapshot(): LibrarySnapshot {
        val books = db.books().all()
        val ids = books.map { it.id }.toSet()
        val keys = books.map { it.sourceKey }.filter { it.isNotEmpty() }.toSet()
        val carried = carriedBooks.update { loaded -> LibrarySnapshotJson.stillCarried(loaded, ids, keys) }
        val built = LibrarySnapshot(
            savedAt = System.currentTimeMillis(),
            installId = installId(),
            books = carried + books.map { b ->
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
                    mono = b.mono,
                    evenVolume = b.evenVolume,
                    eqPreset = b.eqPreset,
                    genre = b.genre,
                    ambience = b.ambience,
                    ambienceVolume = b.ambienceVolume,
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
            },
            settings = settings.playbackNow().let { p ->
                SnapshotSettings(
                    skipBackSec = p.skipBackSec,
                    skipForwardSec = p.skipForwardSec,
                    smartRewind = p.smartRewind,
                    theme = p.theme.name,
                    wifiOnly = settings.driveNow().wifiOnly,
                    shakeToExtend = p.shakeToExtend,
                    fadeOut = p.fadeOut,
                    removePlayedAfterDays = settings.removePlayedAfterDays.first(),
                    booksPerRow = p.booksPerRow,
                    podcastsPerRow = p.podcastsPerRow,
                    toneLight = p.toneLight,
                    toneDark = p.toneDark,
                    automaticAmbience = p.automaticAmbience,
                    nightSleep = p.nightSleep,
                    nightStartHour = p.nightStartHour,
                    nightEndHour = p.nightEndHour,
                    lastSleepChoice = p.lastSleepChoice
                )
            },
            podcasts = db.podcasts().all().map { p ->
                SnapshotPodcast(
                    id = p.id,
                    feedUrl = p.feedUrl,
                    title = p.title,
                    author = p.author,
                    imageUrl = p.imageUrl,
                    customTitle = p.customTitle,
                    customAuthor = p.customAuthor,
                    customImageDriveId = p.customImageDriveId,
                    speed = p.speed,
                    skipSilence = p.skipSilence,
                    voiceBoost = p.voiceBoost,
                    introSkipSec = p.introSkipSec,
                    outroSkipSec = p.outroSkipSec,
                    addedAt = p.addedAt,
                    oldestFirst = p.oldestFirst,
                    mono = p.mono,
                    evenVolume = p.evenVolume,
                    eqPreset = p.eqPreset,
                    autoDownload = p.autoDownload,
                    notifyNew = p.notifyNew,
                    sortOrder = p.sortOrder,
                    ambience = p.ambience,
                    ambienceVolume = p.ambienceVolume,
                    // Favourites a restore brought back but the feed hasn't marked yet are kept too, so a backup
                    // before the first refresh never loses them.
                    favourites = db.podcasts().favouritesOf(p.id).map {
                        SnapshotFavourite(it.guid, it.audioUrl, it.favouritedAt ?: 0L)
                    } + PendingFavourites(context).get(p.id),
                    episodes = listenedTo(p.id) + PendingListening(context).get(p.id)
                )
            }
        )
        return built.copy(removed = liveRemovals(built))
    }

    /** The episodes of a podcast that were started, played or bookmarked, for library.json (ADR 0005). */
    private suspend fun listenedTo(podcastId: String): List<SnapshotEpisode> =
        db.podcasts().listenedOf(podcastId).map { e ->
            SnapshotEpisode(
                guid = e.guid,
                audioUrl = e.audioUrl,
                positionMs = e.positionMs,
                played = e.played,
                playedAt = e.lastPlayedAt,
                bookmarks = db.episodeBookmarks().of(e.id).map {
                    SnapshotBookmark(it.positionMs, it.note, it.createdAt)
                }
            )
        }

    /** library.json from Drive, or null when there is none yet. Throws when it can't be read. */
    private suspend fun readLibrary(rootId: String): LibrarySnapshot? {
        val file = api.findFile(LIBRARY_FILE, rootId) ?: return null
        return LibrarySnapshotJson.decode(api.downloadText(file.id)) ?: throw UnreadableLibraryException()
    }

    /**
     * Brings back every book in library.json that this phone does not have, as "In Google Drive only", and the
     * podcasts it follows. Books whose audio never fully reached Drive can't be restored; they are kept aside
     * and written back into every backup, so their details are never lost.
     */
    private suspend fun restoreMissing(snapshot: LibrarySnapshot): Int {
        val known = db.books().allIds().toSet()
        val knownKeys = db.books().allSourceKeys().toSet()
        val restorable = LibrarySnapshotJson.missing(snapshot, known, knownKeys)
        carriedBooks.save(LibrarySnapshotJson.carried(snapshot, known, knownKeys))
        var count = 0
        for (s in restorable) {
            val dir = BookImporter.bookDir(context, s.id)
            val book = Book(
                id = s.id,
                title = s.title,
                author = s.author,
                series = s.series,
                seriesIndex = s.seriesIndex,
                durationMs = s.durationMs,
                positionMs = s.positionMs,
                speed = s.speed,
                skipSilence = s.skipSilence,
                voiceBoost = s.voiceBoost,
                mono = s.mono,
                evenVolume = s.evenVolume,
                eqPreset = s.eqPreset,
                genre = s.genre,
                ambience = s.ambience,
                ambienceVolume = s.ambienceVolume.coerceIn(0, 100),
                status = runCatching { BookStatus.valueOf(s.status) }.getOrDefault(BookStatus.NOT_STARTED),
                storage = StorageState.FREED,
                driveFolderId = s.driveFolderId,
                sourceKey = s.sourceKey,
                addedAt = s.addedAt,
                lastPlayedAt = s.lastPlayedAt,
                coverDriveId = s.coverDriveId
            )
            val files = s.files.map { f ->
                // library.json is outside data: never let a file name steer the path out of the book's folder.
                val ext = f.name.substringAfterLast('.', "mp3").lowercase().takeIf { BookImporter.isAudio("x.$it") }
                    ?: "mp3"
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
            // One transaction: a book is never restored without its bookmarks.
            db.withTransaction {
                db.books().insertImported(book, files, chapters)
                db.bookmarks().insertAll(
                    s.bookmarks.map {
                        Bookmark(bookId = s.id, positionMs = it.positionMs, note = it.note, createdAt = it.createdAt)
                    }
                )
            }
            // The cover comes after the row exists, so start-up cleanup never takes the folder for a broken import.
            s.coverDriveId?.let { id ->
                runCatching {
                    dir.mkdirs()
                    File(dir, "cover-restored.jpg").apply {
                        writeBytes(api.downloadBytes(id))
                        ImageShrink.shrink(this)
                    }.absolutePath
                }.getOrNull()?.let { path ->
                    db.books().setCover(s.id, path)
                    db.books().setCoverDrive(s.id, id, path)
                }
            }
            count++
        }
        restoreMissingPodcasts(snapshot)
        snapshot.settings?.let { st ->
            val theme = runCatching { ThemeMode.valueOf(st.theme) }.getOrDefault(ThemeMode.SYSTEM)
            settings.restorePlayback(
                PlaybackPrefs(
                    skipBackSec = st.skipBackSec,
                    skipForwardSec = st.skipForwardSec,
                    smartRewind = st.smartRewind,
                    theme = theme,
                    shakeToExtend = st.shakeToExtend,
                    fadeOut = st.fadeOut,
                    booksPerRow = st.booksPerRow,
                    podcastsPerRow = st.podcastsPerRow,
                    toneLight = st.toneLight,
                    toneDark = st.toneDark,
                    automaticAmbience = st.automaticAmbience,
                    nightSleep = st.nightSleep,
                    nightStartHour = st.nightStartHour,
                    nightEndHour = st.nightEndHour,
                    lastSleepChoice = st.lastSleepChoice
                ),
                st.wifiOnly,
                st.removePlayedAfterDays
            )
        }
        return count
    }

    /** Follows again every podcast in library.json this phone lacks. Episodes come from the feed on next refresh. */
    private suspend fun restoreMissingPodcasts(snapshot: LibrarySnapshot) {
        val dao = db.podcasts()
        val known = dao.all().map { it.id }.toSet()
        val missing = snapshot.podcasts.filter { it.id !in known && LibrarySnapshotJson.isSafeId(it.id) }
            .sortedBy { it.sortOrder }
        if (missing.isNotEmpty()) Podcasts.schedulePeriodicRefresh(context)
        // In the backed-up order, after any podcasts this phone already follows.
        val firstPlace = dao.nextSortOrder()
        val pendingFavourites = PendingFavourites(context)
        val pendingListening = PendingListening(context)
        // A podcast followed here before Drive was connected keeps its own settings, but gets back what was listened
        // to; anything already heard on this phone wins (see ListeningRestore).
        for (s in snapshot.podcasts.filter { it.id in known }) {
            pendingListening.put(s.id, s.episodes)
        }
        for ((place, s) in missing.withIndex()) {
            dao.insert(
                Podcast(
                    id = s.id,
                    feedUrl = s.feedUrl,
                    title = s.title,
                    author = s.author,
                    imageUrl = s.imageUrl,
                    customTitle = s.customTitle,
                    customAuthor = s.customAuthor,
                    speed = s.speed,
                    skipSilence = s.skipSilence,
                    voiceBoost = s.voiceBoost,
                    introSkipSec = s.introSkipSec,
                    outroSkipSec = s.outroSkipSec,
                    addedAt = s.addedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    oldestFirst = s.oldestFirst,
                    mono = s.mono,
                    evenVolume = s.evenVolume,
                    eqPreset = s.eqPreset,
                    autoDownload = s.autoDownload,
                    notifyNew = s.notifyNew,
                    sortOrder = firstPlace + place,
                    ambience = s.ambience,
                    ambienceVolume = s.ambienceVolume.coerceIn(0, 100)
                )
            )
            // Marked once the first feed refresh has stored the episodes.
            pendingFavourites.put(s.id, s.favourites)
            pendingListening.put(s.id, s.episodes)
            s.customImageDriveId?.let { driveId ->
                runCatching {
                    val dir = Podcasts.podcastDir(context, s.id).apply { mkdirs() }
                    File(dir, "image-restored.jpg").apply { writeBytes(api.downloadBytes(driveId)) }.absolutePath
                }.getOrNull()?.let { path ->
                    dao.setCustomImage(s.id, path)
                    dao.setCustomImageDrive(s.id, driveId, path)
                }
            }
        }
    }

    /**
     * Uploads only read the phone's files, so they must run even when storage is low: freeing space needs them.
     * Downloads write, so they wait until there is room.
     */
    private inline fun <reified W : ListenableWorker> transfer(
        bookId: String,
        wifiOnly: Boolean
    ): OneTimeWorkRequest = OneTimeWorkRequestBuilder<W>()
        .setInputData(workDataOf(KEY_BOOK_ID to bookId))
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresStorageNotLow(W::class == DownloadBookWorker::class)
                .build()
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .addTag(TRANSFER_TAG)
        .build()

    /** True while a book upload or download is moving bytes; restarting the app now would cut it off. */
    suspend fun transferRunning(): Boolean =
        work.getWorkInfosByTagFlow(TRANSFER_TAG).first().any { it.state == WorkInfo.State.RUNNING }

    companion object {
        const val ROOT_FOLDER = "Lydbøker"
        const val LIBRARY_FILE = "library.json"
        const val KEY_BOOK_ID = "bookId"
        const val KEY_PROGRESS = "progress"
        private const val TAG = "DriveSync"
        private const val BACKUP_NAME = "library-backup"
        private const val TRANSFER_TAG = "book-transfer"
        private const val BACKUP_DELAY_MIN = 3L
        private const val BACKUP_BACKOFF_MIN = 2L

        /** In filesDir once this install has connected Drive; see [connectNow]. */
        private const val RESTORED_MARKER = "drive-restored"

        private const val INSTALL_ID_FILE = "drive/install-id"

        fun uploadName(bookId: String) = "upload-$bookId"

        fun downloadName(bookId: String) = "download-$bookId"

        /** Drive folder for one book: readable name plus a short id so two books never share a folder. */
        fun folderName(book: Book): String {
            val clean = book.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80)
            return "$clean (${book.id.take(6)})"
        }
    }
}
