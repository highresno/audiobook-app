package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmbienceManifestTest {
    private val text = """
        {"version": 1, "tracks": [
          {"mood": "fantasy", "file": "fantasy-2.ogg", "size": 2000, "md5": "b", "license": "CC0-1.0"},
          {"mood": "fantasy", "file": "fantasy-1.ogg", "size": 1000, "md5": "a", "extra": true},
          {"mood": "calm", "file": "calm-1.ogg", "size": 1000, "md5": "c"},
          {"mood": "fantasy", "file": "../escape.ogg", "size": 10, "md5": "x"},
          {"mood": "fantasy", "file": "huge.ogg", "size": 999999999999, "md5": "y"}
        ]}
    """.trimIndent()

    @Test
    fun readsAMoodsTracksInFileOrder() {
        val m = AmbienceManifest.parse(text)!!
        assertEquals(listOf("fantasy-1.ogg", "fantasy-2.ogg"), m.tracksOf(Ambience.FANTASY).map { it.file })
        assertEquals(listOf("calm-1.ogg"), m.tracksOf(Ambience.CALM).map { it.file })
        assertEquals(emptyList<AmbienceManifest.Track>(), m.tracksOf(Ambience.DRAMA))
    }

    @Test
    fun unsafeNamesAndHugeFilesAreLeftOut() {
        val files = AmbienceManifest.parse(text)!!.tracksOf(Ambience.FANTASY).map { it.file }
        assertEquals(false, files.contains("../escape.ogg"))
        assertEquals(false, files.contains("huge.ogg"))
    }

    @Test
    fun brokenTextIsNoManifest() {
        assertNull(AmbienceManifest.parse("not json"))
    }
}
