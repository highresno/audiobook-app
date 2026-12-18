package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbienceTest {
    @Test
    fun storedNamesAreUniqueAndReadBack() {
        assertEquals(Ambience.entries.size, Ambience.entries.map { it.stored }.toSet().size)
        Ambience.entries.forEach { assertEquals(it, Ambience.of(it.stored)) }
        assertNull(Ambience.of(AmbienceRules.OFF))
        assertNull(Ambience.of(null))
        assertNull(Ambience.of("something new"))
    }

    @Test
    fun podcastsOfferOnlyTheMadeSounds() {
        assertEquals(
            listOf(Ambience.RAIN, Ambience.FIREPLACE, Ambience.WIND, Ambience.SPACE_HUM),
            Ambience.choicesFor(isEpisode = true)
        )
        assertEquals(Ambience.entries, Ambience.choicesFor(isEpisode = false))
    }

    @Test
    fun ownChoiceAlwaysWins() {
        val own = AmbienceChoice(stored = Ambience.RAIN.stored)
        assertEquals(ResolvedAmbience(Ambience.RAIN, false), AmbienceRules.resolve(own, true, "Fantasy", false))
        val off = AmbienceChoice(stored = AmbienceRules.OFF)
        assertEquals(ResolvedAmbience(null, false), AmbienceRules.resolve(off, true, "Fantasy", false))
    }

    @Test
    fun automaticPicksFromTheGenreOnlyWhenNothingWasChosen() {
        val none = AmbienceChoice()
        assertEquals(ResolvedAmbience(Ambience.FANTASY, true), AmbienceRules.resolve(none, true, "Fantasy", false))
        assertEquals(ResolvedAmbience(null, false), AmbienceRules.resolve(none, false, "Fantasy", false))
        assertEquals(ResolvedAmbience(null, false), AmbienceRules.resolve(none, true, "Biography", false))
        assertEquals(ResolvedAmbience(null, false), AmbienceRules.resolve(none, true, null, false))
    }

    @Test
    fun podcastsNeverGetAutomaticNorMusic() {
        assertNull(AmbienceRules.resolve(AmbienceChoice(), true, "Fantasy", true).ambience)
        val music = AmbienceChoice(stored = Ambience.CALM.stored)
        assertNull(AmbienceRules.resolve(music, false, null, true).ambience)
        val sound = AmbienceChoice(stored = Ambience.WIND.stored)
        assertEquals(Ambience.WIND, AmbienceRules.resolve(sound, false, null, true).ambience)
    }

    @Test
    fun gainFollowsSliderLoudnessAndFade() {
        assertEquals(0.2f, AmbienceRules.gain(20, null), 0.001f)
        assertEquals(0.2f, AmbienceRules.gain(20, AmbienceRules.TYPICAL_NARRATION_DB), 0.001f)
        // 6 dB louder narration: about twice the ambience; 6 dB quieter: about half.
        assertEquals(0.4f, AmbienceRules.gain(20, -14f), 0.01f)
        assertEquals(0.1f, AmbienceRules.gain(20, -26f), 0.01f)
        assertEquals(0.1f, AmbienceRules.gain(20, null, fade = 0.5f), 0.001f)
        assertEquals(0f, AmbienceRules.gain(0, -10f), 0f)
    }

    @Test
    fun gainStaysInRange() {
        assertEquals(1f, AmbienceRules.gain(100, 0f), 0f)
        assertTrue(AmbienceRules.gain(100, -80f) > 0.2f)
        assertFalse(AmbienceRules.gain(150, null) > 1f)
    }
}
