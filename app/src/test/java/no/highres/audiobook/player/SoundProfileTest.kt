package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundProfileTest {
    @Test
    fun offHasNoBandsAndTheOthersCoverTheWholeRange() {
        assertTrue(SoundProfile.eqBands(EqPreset.OFF).isEmpty())
        listOf(EqPreset.CLARITY, EqPreset.LESS_BOOM).forEach { p ->
            val bands = SoundProfile.eqBands(p)
            assertEquals(SoundProfile.CUTOFFS_HZ, bands.map { it.cutoffHz })
            assertTrue(bands.all { it.gainDb in -12f..6f })
        }
    }

    @Test
    fun lessBoomOnlyLowersTheLowEnd() {
        val bands = SoundProfile.eqBands(EqPreset.LESS_BOOM)
        assertTrue(bands.filter { it.cutoffHz <= 500f }.all { it.gainDb < 0 })
        assertTrue(bands.filter { it.cutoffHz > 500f }.all { it.gainDb == 0f })
    }

    @Test
    fun processingIsOnlyNeededForEvenVolumeOrEq() {
        assertFalse(SoundProfile.needsProcessing(SoundChoices()))
        assertFalse(SoundProfile.needsProcessing(SoundChoices(mono = true)))
        assertTrue(SoundProfile.needsProcessing(SoundChoices(evenVolume = true)))
        assertTrue(SoundProfile.needsProcessing(SoundChoices(eq = EqPreset.CLARITY)))
        assertNull(SoundProfile.leveller(false))
    }

    @Test
    fun monoIsTheAverageOfBothSidesWithoutOverflow() {
        assertEquals(150.toShort(), SoundProfile.monoSample(100, 200))
        assertEquals(Short.MAX_VALUE, SoundProfile.monoSample(Short.MAX_VALUE, Short.MAX_VALUE))
        assertEquals(0.toShort(), SoundProfile.monoSample(Short.MIN_VALUE, Short.MAX_VALUE))
    }

    @Test
    fun storedPresetsRoundTripAndUnknownOnesAreOff() {
        EqPreset.entries.forEach { assertEquals(it, EqPreset.of(it.stored)) }
        assertEquals(EqPreset.OFF, EqPreset.of(42))
    }
}
