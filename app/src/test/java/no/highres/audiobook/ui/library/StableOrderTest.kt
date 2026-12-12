package no.highres.audiobook.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class StableOrderTest {
    private fun keep(previous: List<String>, fresh: List<String>) = StableOrder.keep(previous, fresh) { it }

    @Test
    fun firstTimeTakesTheFreshOrder() {
        assertEquals(listOf("b", "a"), keep(emptyList(), listOf("b", "a")))
    }

    @Test
    fun aBookPlayedNowDoesNotJumpToTheTop() {
        // "c" was just played, so the database now sorts it first; the screen keeps it where it was.
        assertEquals(listOf("a", "b", "c"), keep(listOf("a", "b", "c"), listOf("c", "a", "b")))
    }

    @Test
    fun aNewBookComesFirstAndAGoneOneLeaves() {
        assertEquals(listOf("n", "a", "c"), keep(listOf("a", "b", "c"), listOf("n", "c", "a")))
    }
}
