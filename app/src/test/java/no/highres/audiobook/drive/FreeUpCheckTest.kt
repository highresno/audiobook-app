package no.highres.audiobook.drive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeUpCheckTest {
    private val md5 = "9e107d9d372bb6826bd81d3542a419d6"
    private val good = DriveFile("f1", "01.mp3", md5, 1000L)

    @Test
    fun `the same size and checksum in Drive allow freeing up`() {
        assertTrue(FreeUpCheck.copyMatches(good, 1000L, md5))
        assertTrue(FreeUpCheck.copyMatches(good, 1000L, md5.uppercase()))
    }

    @Test
    fun `a missing or trashed Drive copy never allows a delete`() {
        assertFalse(FreeUpCheck.copyMatches(null, 1000L, md5))
        assertFalse(FreeUpCheck.copyMatches(good.copy(trashed = true), 1000L, md5))
    }

    @Test
    fun `a different checksum never allows a delete`() {
        assertFalse(FreeUpCheck.copyMatches(good, 1000L, "00000000000000000000000000000000"))
    }

    @Test
    fun `a different or unknown size never allows a delete`() {
        assertFalse(FreeUpCheck.copyMatches(good, 999L, md5))
        assertFalse(FreeUpCheck.copyMatches(good.copy(size = null), 1000L, md5))
    }

    @Test
    fun `a missing checksum on either side never allows a delete`() {
        assertFalse(FreeUpCheck.copyMatches(good.copy(md5 = null), 1000L, md5))
        assertFalse(FreeUpCheck.copyMatches(good, 1000L, null))
        assertFalse(FreeUpCheck.copyMatches(good, 1000L, ""))
    }

    @Test
    fun `a phone file that changed since upload must be uploaded again first`() {
        assertTrue(FreeUpCheck.changedOnPhone(md5, "00000000000000000000000000000000"))
        assertFalse(FreeUpCheck.changedOnPhone(md5, md5.uppercase()))
        // Nothing to compare with: the copy check decides.
        assertFalse(FreeUpCheck.changedOnPhone(null, md5))
        assertFalse(FreeUpCheck.changedOnPhone(md5, null))
    }
}
