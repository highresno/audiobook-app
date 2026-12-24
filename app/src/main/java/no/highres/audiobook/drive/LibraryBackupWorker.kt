package no.highres.audiobook.drive

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.AppContainer
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.StorageState

/**
 * Writes library.json and any changed covers to Drive. library.json matters most, so a cover or podcast image
 * that fails never stops it: images are tried one by one, and a broken one is left for the next run.
 */
class LibraryBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { work() }

    private suspend fun work(): Result {
        val container = (applicationContext as AudiobookApp).container
        val settings = container.settings.driveNow()
        val root = settings.rootFolderId
        if (!settings.connected || root == null) return Result.success()
        val api = container.drive.api
        val books = container.db.books()
        container.drive.onBackupStarted()
        var imagesLeft = false
        return try {
            // If the Lydbøker folder was deleted or trashed, make it again instead of silently skipping the backup.
            val rootId = api.getFile(root)?.id
                ?: api.findOrCreateFolder(DriveSync.ROOT_FOLDER, null).id.also {
                    container.settings.replaceRootFolderIfConnected(it)
                }
            // A failed check (offline, Drive busy) never stops library.json; it runs again on a later backup.
            try {
                checkDriveCopies(container, api)
            } catch (e: IOException) {
                // Also Drive's own errors (DriveApi.HttpException is an IOException).
                Log.w(TAG, "Couldn't check the Drive copies", e)
            }
            for (b in books.all()) {
                val cover = b.coverPath ?: continue
                val folder = b.driveFolderId ?: continue
                if (cover == b.coverDrivePath || !File(cover).exists()) continue
                imagesLeft = !tryImage {
                    // The book's folder may be gone from Drive; its next upload makes it again.
                    if (api.getFile(folder) == null) return@tryImage
                    val bytes = File(cover).readBytes()
                    // The name stays cover.jpg, which restore looks for; the type says what it really is.
                    val uploaded = api.putSmallFile(b.coverDriveId, "cover.jpg", folder, ImageType.mimeOf(bytes), bytes)
                    books.setCoverDrive(b.id, uploaded.id, cover)
                } || imagesLeft
            }
            renameFolders(books.all(), api)
            // Custom podcast images live next to library.json; episodes never go to Drive.
            val podcasts = container.db.podcasts()
            for (p in podcasts.all()) {
                val image = p.customImagePath ?: continue
                if (image == p.customImageDrivePath || !File(image).exists()) continue
                imagesLeft = !tryImage {
                    val name = "podcast-${p.id}.jpg"
                    val bytes = File(image).readBytes()
                    val uploaded = api.putSmallFile(p.customImageDriveId, name, rootId, ImageType.mimeOf(bytes), bytes)
                    podcasts.setCustomImageDrive(p.id, uploaded.id, image)
                } || imagesLeft
            }
            // Read, merge, and write only if nobody wrote library.json in between. Drive has no If-Match for
            // files, so its checksum is compared again just before the write; another phone's write in that
            // gap means read and merge again (a few times at most), so neither phone's changes are lost.
            var written = false
            for (round in 1..WRITE_ROUNDS) {
                val existing = api.findFile(DriveSync.LIBRARY_FILE, rootId)
                val current = existing?.let { api.downloadText(it.id) }
                val mine = container.drive.snapshot()
                val merged = when (val plan = LibraryMerge.plan(current, mine)) {
                    // A library.json from a newer version of the app is never overwritten by this older one.
                    LibraryMerge.Plan.KeepNewer -> {
                        Log.w(TAG, "library.json was written by a newer app version; not overwriting it")
                        return Result.success()
                    }

                    // There but unreadable: it may hold another phone's books, so it is never replaced. Say so
                    // calmly and stop; Retry, or the next library change, tries again.
                    LibraryMerge.Plan.Unreadable -> {
                        Log.w(TAG, "library.json in Drive can't be read; not overwriting it")
                        container.settings.setDriveProblem(DriveProblem.UNREADABLE_LIBRARY)
                        return Result.failure()
                    }

                    // Another phone may have written it last: its books and podcasts that this phone lacks are kept.
                    is LibraryMerge.Plan.Write -> plan.snapshot
                }
                if (merged.books.size != mine.books.size || merged.podcasts.size != mine.podcasts.size) {
                    Log.w(TAG, "library.json was written by another install; keeping its extra books and podcasts")
                }
                val text = LibrarySnapshotJson.encode(merged)
                val now = existing?.let { api.getFile(it.id) }
                if (existing != null && now != null && now.md5 != existing.md5) continue
                api.putSmallFile(existing?.id, DriveSync.LIBRARY_FILE, rootId, "application/json", text.toByteArray())
                written = true
                break
            }
            if (!written) throw IOException("library.json kept changing in Drive")
            container.settings.setLastBackupAt(System.currentTimeMillis())
            if (settings.problem == DriveProblem.UNREADABLE_LIBRARY) container.settings.setDriveProblem(null)
            // A change that arrived while this ran has already queued a follow-up backup (DriveSync.scheduleBackup).
            if (imagesLeft && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveApi.HttpException) {
            val problem = e.problem
            if (problem != null) {
                // Drive is full or refuses access: say so instead of retrying. The next change tries again.
                container.settings.setDriveProblem(problem)
                Result.failure()
            } else {
                if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        } catch (_: IOException) {
            // Offline or Drive is having trouble. Give up after a while; the next library change tries again.
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        } catch (_: Exception) {
            Result.failure()
        }
    }

    /**
     * Once a day: a book marked "Backed up" whose folder or files were deleted or trashed in Drive goes back to
     * "On this phone only" and is uploaded again, cover included. Freed books are left alone (their only copy is
     * Drive; Download says what is wrong), and nothing on the phone is ever deleted here.
     */
    private suspend fun checkDriveCopies(container: AppContainer, api: DriveApi) {
        val now = System.currentTimeMillis()
        if (!DriveCopyCheck.isDue(container.settings.lastCopyCheckAt(), now)) return
        val books = container.db.books()
        for (b in books.all()) {
            if (b.storage != StorageState.BACKED_UP) continue
            val files = books.files(b.id)
            if (files.any { !File(it.localPath).exists() }) continue
            val missing = DriveCopyCheck.needsUpload(files.map { it.driveFileId }) { id -> api.getFile(id) != null }
            if (!missing) continue
            Log.w(TAG, "A backed-up book is gone from Drive; uploading it again")
            books.setStorage(b.id, StorageState.LOCAL)
            books.setCoverDrive(b.id, null, null)
            container.drive.enqueueUpload(b.id)
        }
        container.settings.setLastCopyCheckAt(now)
    }

    /**
     * A book given another title gets its Drive folder renamed to match, so the folder can be recognised there. The
     * name last given is remembered, so nothing is asked of Drive when no title changed. Never stops the backup.
     */
    private suspend fun renameFolders(books: List<Book>, api: DriveApi) {
        val names = applicationContext.getSharedPreferences(FOLDER_NAMES, Context.MODE_PRIVATE)
        for (b in books) {
            val folder = b.driveFolderId ?: continue
            val name = DriveSync.folderName(b)
            if (names.getString(folder, null) == name) continue
            try {
                val now = api.getFile(folder) ?: continue
                if (now.name != name) api.rename(folder, name)
                names.edit { putString(folder, name) }
            } catch (e: DriveAuthException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't rename a book's Drive folder", e)
            }
        }
    }

    /**
     * Runs one image upload. Returns false when it should be tried again later (a network or server error).
     * A file Drive refuses (4xx) is skipped until the next backup, so it can never block library.json.
     */
    private suspend fun tryImage(upload: suspend () -> Unit): Boolean = try {
        upload()
        true
    } catch (e: DriveAuthException) {
        throw e
    } catch (e: DriveApi.HttpException) {
        e.code in 400..499
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        false
    }

    private companion object {
        const val TAG = "LibraryBackup"
        const val MAX_ATTEMPTS = 8
        const val FOLDER_NAMES = "drive_folder_names"

        /** How many times to read and merge again when another phone wrote library.json at the same moment. */
        const val WRITE_ROUNDS = 3
    }
}
