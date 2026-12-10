package no.highres.audiobook.drive

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File
import java.io.IOException
import no.highres.audiobook.AudiobookApp

/** Writes library.json and any changed covers to Drive. */
class LibraryBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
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
            val existing = api.findFile(DriveSync.LIBRARY_FILE, root)
            api.putSmallFile(existing?.id, DriveSync.LIBRARY_FILE, root, "application/json", text.toByteArray())
            container.settings.setLastBackupAt(System.currentTimeMillis())
            Result.success()
        } catch (_: DriveAuthException) {
            container.settings.setNeedsReconnect(true)
            Result.failure()
        } catch (_: IOException) {
            Result.retry()
        }
    }
}
