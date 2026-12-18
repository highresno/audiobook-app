package no.highres.audiobook.player

import no.highres.audiobook.settings.PlaybackPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSettingsTest {
    @Test
    fun mixingWithOtherAppsIsOffUntilTurnedOn() {
        assertFalse(PlaybackSettings.from(PlaybackPrefs()).mixWithOthers)
        assertTrue(PlaybackSettings.from(PlaybackPrefs(mixWithOthers = true)).mixWithOthers)
    }
}
