package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveProblemTest {
    private fun body(reason: String) =
        """{"error":{"errors":[{"domain":"global","reason":"$reason","message":"x"}],"code":403,"message":"x"}}"""

    @Test
    fun aFullDriveIsAProblemToShow() {
        assertEquals(DriveProblem.FULL, DriveProblem.of(403, body("storageQuotaExceeded")))
        assertEquals(DriveProblem.FULL, DriveProblem.of(403, body("quotaExceeded")))
    }

    @Test
    fun refusedAccessIsAProblemToShow() {
        assertEquals(DriveProblem.NO_PERMISSION, DriveProblem.of(403, body("insufficientFilePermissions")))
        assertEquals(DriveProblem.NO_PERMISSION, DriveProblem.of(403, body("appNotAuthorizedToFile")))
    }

    @Test
    fun rateLimitsAndServerErrorsAreRetriedAsBefore() {
        assertNull(DriveProblem.of(403, body("userRateLimitExceeded")))
        assertNull(DriveProblem.of(403, body("rateLimitExceeded")))
        assertNull(DriveProblem.of(500, body("storageQuotaExceeded")))
        assertNull(DriveProblem.of(403, "not json"))
    }

    @Test
    fun storedNamesReadBack() {
        assertEquals(DriveProblem.FULL, DriveProblem.parse("FULL"))
        assertNull(DriveProblem.parse("SOMETHING_NEW"))
        assertNull(DriveProblem.parse(null))
    }
}
