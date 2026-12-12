package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupScheduleTest {
    @Test
    fun `a backup sleeping in its backoff is replaced so the change is not stuck for hours`() {
        assertEquals(
            BackupEnqueue.REPLACE,
            BackupSchedule.policy(BackupWork.BACKING_OFF, now = false, followUpQueued = false)
        )
    }

    @Test
    fun `a burst of changes keeps the waiting backup`() {
        assertEquals(BackupEnqueue.KEEP, BackupSchedule.policy(BackupWork.WAITING, now = false, followUpQueued = false))
    }

    @Test
    fun `back up now replaces a waiting backup`() {
        assertEquals(
            BackupEnqueue.REPLACE,
            BackupSchedule.policy(BackupWork.WAITING, now = true, followUpQueued = false)
        )
    }

    @Test
    fun `a change during a running backup queues exactly one follow-up`() {
        assertEquals(
            BackupEnqueue.APPEND,
            BackupSchedule.policy(BackupWork.RUNNING, now = false, followUpQueued = false)
        )
        assertNull(BackupSchedule.policy(BackupWork.RUNNING, now = false, followUpQueued = true))
        assertNull(BackupSchedule.policy(BackupWork.RUNNING, now = true, followUpQueued = true))
    }

    @Test
    fun `no backup at all starts one`() {
        assertEquals(BackupEnqueue.REPLACE, BackupSchedule.policy(BackupWork.NONE, now = false, followUpQueued = false))
    }
}
