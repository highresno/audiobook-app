package no.highres.audiobook.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverResultsTest {
    private fun m(title: String, cover: String?, source: MetadataMatch.Source) = MetadataMatch(title, "", cover, source)

    @Test
    fun sourcesTakeTurnsAndCoverlessMatchesAreLeftOut() {
        val google = listOf(
            m("g1", "https://g/1", MetadataMatch.Source.GOOGLE_BOOKS),
            m("g2", null, MetadataMatch.Source.GOOGLE_BOOKS),
            m("g3", "https://g/3", MetadataMatch.Source.GOOGLE_BOOKS)
        )
        val apple = listOf(m("a1", "https://a/1", MetadataMatch.Source.ITUNES))
        val open =
            listOf(
                m("o1", "", MetadataMatch.Source.OPEN_LIBRARY),
                m("o2", "https://o/2", MetadataMatch.Source.OPEN_LIBRARY)
            )
        assertEquals(listOf("g1", "a1", "o2", "g3"), CoverResults.merge(listOf(google, apple, open)).map { it.title })
    }

    @Test
    fun eachCoverShowsOnce() {
        val a = listOf(m("x", "https://same", MetadataMatch.Source.ITUNES))
        val b = listOf(m("y", "https://same", MetadataMatch.Source.ITUNES))
        assertEquals(listOf("x"), CoverResults.merge(listOf(a, b)).map { it.title })
    }

    @Test
    fun atMostThirtyCovers() {
        val many = (1..50).map { m("t$it", "https://c/$it", MetadataMatch.Source.GOOGLE_BOOKS) }
        assertEquals(CoverResults.MAX_COVERS, CoverResults.merge(listOf(many)).size)
        assertEquals(emptyList<MetadataMatch>(), CoverResults.merge(emptyList()))
    }
}
