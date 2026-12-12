package no.highres.audiobook.drive

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.AudiobookApp

/** Writes library.json and any changed covers to Drive. */
class LibraryBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { work() }

    private suspend fun work(): Result {
        val container = (applicationContext as AudiobookApp).container
        val settings = container.settings.driveNow()
        val root = settings.rootFolderId
        if (!settings.connected || root == null) return Result.success()
        val api = container.drive.api
        val books = container.db.books()
        return try {
            for (b in books.all()) {
                val cover = b.coverPath ?: continue
                val folder = b.driveFolderId ?: continue
                if (cover == b.coverDrivePath || !File(cover).exists()) continue
                val uploaded = api.putSmallFile(
                    b.coverDriveId,
                    "cover.jpg",
                    folder,
                    "image/jpeg",
                    File(cover).readBytes()
                )
                books.setCoverDrive(b.id, uploaded.id, cover)
            }
            val text = LibrarySnapshotJson.encode(container.drive.snapshot())
            // If the Lydbøker folder was deleted or trashed, make it again instead of silently skipping the backup.
            val rootId = api.getFile(root)?.id
                ?: api.findOrCreateFolder(DriveSync.ROOT_FOLDER, null).id.also { container.settings.setConnected(it) }
            val existing = api.findFile(DriveSync.LIBRARY_FILE, rootId)
            api.putSmallFile(existing?.id, DriveSync.LIBRARY_FILE, rootId, "application/json", text.toByteArray())
            container.settings.setLastBackupAt(System.currentTimeMillis())
            Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.failure()
        }
    }
}
