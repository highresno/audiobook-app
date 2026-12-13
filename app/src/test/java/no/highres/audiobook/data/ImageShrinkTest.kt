package no.highres.audiobook.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageShrinkTest {
    @Test
    fun portraitPhotosStoredSidewaysAreTurnedUpright() {
        assertEquals(90 to false, ImageShrink.turnFor(6))
        assertEquals(270 to false, ImageShrink.turnFor(8))
        assertEquals(180 to false, ImageShrink.turnFor(3))
    }

    @Test
    fun normalAndUnknownOrientationsAreLeftAlone() {
        assertEquals(0 to false, ImageShrink.turnFor(1))
        assertEquals(0 to false, ImageShrink.turnFor(0))
        assertEquals(0 to false, ImageShrink.turnFor(42))
    }

    @Test
    fun mirroredOrientationsAreMirroredAfterTurning() {
        assertEquals(0 to true, ImageShrink.turnFor(2))
        assertEquals(180 to true, ImageShrink.turnFor(4))
        assertEquals(90 to true, ImageShrink.turnFor(5))
        assertEquals(270 to true, ImageShrink.turnFor(7))
    }

    @Test
    fun bigImagesShrinkToTheLongestSide() {
        assertEquals(1024 to 768, ImageShrink.targetSize(4000, 3000))
        assertEquals(800 to 600, ImageShrink.targetSize(800, 600))
    }
}
