package no.highres.audiobook.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesGroupsTest {
    private data class B(val title: String, val series: String?, val index: Double?)

    private fun groups(vararg books: B) = SeriesGroups.of(books.toList(), { it.series }, { it.index }, { it.title })

    @Test
    fun booksAreGroupedBySeriesAndSortedByNumber() {
        val g = groups(
            B("Three", "Expanse", 3.0),
            B("One", "Expanse", 1.0),
            B("Loose", null, null),
            B("Half", "Expanse", 1.5),
            B("Alpha", "Ørnen", 1.0),
            B("Blank", "  ", 1.0)
        )
        assertEquals(listOf("Expanse", "Ørnen"), g.map { it.series })
        assertEquals(listOf("One", "Half", "Three"), g[0].books.map { it.title })
    }

    @Test
    fun booksWithoutANumberComeLastByTitle() {
        val g = groups(B("b", "S", null), B("A", "S", null), B("Two", "S", 2.0))
        assertEquals(listOf("Two", "A", "b"), g.single().books.map { it.title })
    }

    @Test
    fun seriesNamesSortIgnoringCaseAndAccents() {
        val g = groups(B("x", "zeta", 1.0), B("y", "Élan", 1.0), B("z", "alpha", 1.0))
        assertEquals(listOf("alpha", "Élan", "zeta"), g.map { it.series })
    }
}
