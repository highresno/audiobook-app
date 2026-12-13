package no.highres.audiobook.drive

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveCopyCheckTest {
    private val day = DriveCopyCheck.EVERY_MS

    @Test
    fun checksOnceADay() {
        assertTrue(DriveCopyCheck.isDue(null, 1_000L))
        assertFalse(DriveCopyCheck.isDue(10_000L, 10_000L + day - 1))
        assertTrue(DriveCopyCheck.isDue(10_000L, 10_000L + day))
    }

    @Test
    fun aClockSetBackChecksAgain() {
        assertTrue(DriveCopyCheck.isDue(10_000L, 5_000L))
    }

    @Test
    fun aBookWhoseFilesAreAllInDriveStays() = runTest {
        assertFalse(DriveCopyCheck.needsUpload(listOf("a", "b")) { true })
    }

    @Test
    fun aMissingOrTrashedFileSendsTheBookUpAgain() = runTest {
        assertTrue(DriveCopyCheck.needsUpload(listOf("a", "b")) { it != "b" })
    }

    @Test
    fun aFileWithoutADriveIdSendsTheBookUpAgain() = runTest {
        assertTrue(DriveCopyCheck.needsUpload(listOf("a", null)) { true })
    }

    @Test
    fun aBookWithNoFilesInDriveSendsItUpAgain() = runTest {
        assertTrue(DriveCopyCheck.needsUpload(emptyList()) { true })
    }
}
