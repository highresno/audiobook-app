package no.highres.audiobook.auto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedCallersTest {
    private val own = "no.highres.audiobook"

    @Test
    fun carSystemAndTheAppMayBrowse() {
        assertTrue(TrustedCallers.allowed("com.google.android.projection.gearhead", own, trusted = false))
        assertTrue(TrustedCallers.allowed("com.android.systemui", own, trusted = false))
        assertTrue(TrustedCallers.allowed(own, own, trusted = false))
        assertTrue(TrustedCallers.allowed("some.media.app", own, trusted = true))
        assertTrue(TrustedCallers.allowed(null, own, trusted = false, uid = 1002))
    }

    @Test
    fun otherAppsMayNot() {
        assertFalse(TrustedCallers.allowed("com.example.snoop", own, trusted = false, uid = 10_123))
        assertFalse(TrustedCallers.allowed(null, own, trusted = false, uid = 10_123))
    }

    @Test
    fun onlyKnownCallersMayChooseWhatPlays() {
        val legacy = "android.media.session.MediaController"
        assertTrue(TrustedCallers.mayChangeItems(legacy, own, trusted = false, uid = 10_200, legacyPackage = legacy))
        assertTrue(
            TrustedCallers.mayChangeItems(
                "com.google.android.projection.gearhead",
                own,
                trusted = false,
                uid = 10_300,
                legacyPackage = legacy
            )
        )
        assertFalse(
            TrustedCallers.mayChangeItems(
                "com.example.remote",
                own,
                trusted = false,
                uid = 10_400,
                legacyPackage = legacy
            )
        )
    }
}
