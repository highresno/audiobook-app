package no.highres.audiobook.drive

/** What the library backup's unique work is doing when a new change asks for a backup. */
enum class BackupWork { NONE, WAITING, BACKING_OFF, RUNNING }

/** How a new backup request joins the existing one. */
enum class BackupEnqueue { KEEP, REPLACE, APPEND }

/**
 * Decides how a change schedules the library backup, so no change ever waits behind a long retry.
 *
 * - Waiting for its normal delay: keep it, so a burst of changes makes one backup.
 * - Sleeping in a retry backoff: start a fresh one with the normal delay instead.
 * - Running: queue one follow-up after it, since the running backup may have missed this change.
 * - "Back up now" replaces anything that is not running.
 */
object BackupSchedule {
    /** Null means nothing to enqueue: a follow-up is already queued behind the running backup. */
    fun policy(existing: BackupWork, now: Boolean, followUpQueued: Boolean): BackupEnqueue? = when (existing) {
        BackupWork.RUNNING -> if (followUpQueued) null else BackupEnqueue.APPEND
        BackupWork.BACKING_OFF -> BackupEnqueue.REPLACE
        BackupWork.WAITING -> if (now) BackupEnqueue.REPLACE else BackupEnqueue.KEEP
        BackupWork.NONE -> BackupEnqueue.REPLACE
    }
}
