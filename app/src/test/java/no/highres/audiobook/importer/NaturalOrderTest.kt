package no.highres.audiobook.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    @Test
    fun sortsNumbersByValue() {
        val names = listOf("10.mp3", "2.mp3", "1.mp3", "Part 11.mp3", "Part 9.mp3", "001 Intro.mp3")
        assertEquals(
            listOf("001 Intro.mp3", "2.mp3", "10.mp3", "Part 9.mp3", "Part 11.mp3"),
            names.filter { it != "1.mp3" }.sortedWith(NaturalOrder)
        )
        assertEquals(listOf("1.mp3", "2.mp3", "10.mp3"), listOf("10.mp3", "2.mp3", "1.mp3").sortedWith(NaturalOrder))
    }

    @Test
    fun ignoresCase() {
        assertEquals(listOf("a.mp3", "B.mp3", "c.mp3"), listOf("c.mp3", "B.mp3", "a.mp3").sortedWith(NaturalOrder))
    }
}
