package no.highres.audiobook.drive

/**
 * Decides when the backup checks that books marked "Backed up" really still are in Drive (someone may have
 * deleted or trashed their folder there), and which books must go up again. It never touches files on the phone.
 */
object DriveCopyCheck {
    /** At most once a day: each check asks Drive about every backed-up file. */
    const val EVERY_MS = 24 * 60 * 60_000L

    fun isDue(lastCheckAt: Long?, nowMs: Long): Boolean =
        lastCheckAt == null || nowMs - lastCheckAt >= EVERY_MS || nowMs < lastCheckAt

    /**
     * True when the book must be uploaded again: one of its files has no Drive id, or Drive no longer has it
     * ([present] is false for a missing or trashed file).
     */
    suspend fun needsUpload(driveIds: List<String?>, present: suspend (String) -> Boolean): Boolean {
        if (driveIds.isEmpty()) return true
        for (id in driveIds) if (id == null || !present(id)) return true
        return false
    }
}
