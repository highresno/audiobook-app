package no.highres.audiobook.widget

import no.highres.audiobook.player.ItemKind
import no.highres.audiobook.player.PlayableItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetInfoTest {
    private fun book(positionMs: Long = 0) = PlayableItem(
        id = "b1",
        kind = ItemKind.BOOK,
        title = "The Hobbit",
        subtitle = "J. R. R. Tolkien",
        artwork = "/covers/b1.jpg",
        durationMs = 1_000_000,
        positionMs = positionMs,
        speed = 1f,
        skipSilence = false,
        voiceBoost = false,
        pausedAt = null,
        finished = false
    )

    @Test
    fun showsTheItem() {
        val info = WidgetInfo.of(book(), playing = true, sleepOn = true, skipBackSec = 15, skipForwardSec = 30)
        assertTrue(info.hasItem)
        assertEquals("The Hobbit", info.title)
        assertEquals("J. R. R. Tolkien", info.subtitle)
        assertTrue(info.playing)
        assertTrue(info.sleepOn)
    }

    @Test
    fun nothingPlayedYetHasNoControlsState() {
        val info = WidgetInfo.of(null, playing = true, sleepOn = true, skipBackSec = 15, skipForwardSec = 30)
        assertFalse(info.hasItem)
        assertFalse(info.playing)
        assertFalse(info.sleepOn)
    }

    @Test
    fun positionTicksDoNotChangeWhatIsDrawn() {
        val a = WidgetInfo.of(book(positionMs = 1_000), true, false, 15, 30)
        val b = WidgetInfo.of(book(positionMs = 9_000), true, false, 15, 30)
        assertEquals(a, b)
    }

    @Test
    fun skipLabelsFollowTheSettings() {
        val a = WidgetInfo.of(book(), true, false, 15, 30)
        val b = WidgetInfo.of(book(), true, false, 10, 60)
        assertFalse(a == b)
    }
}
