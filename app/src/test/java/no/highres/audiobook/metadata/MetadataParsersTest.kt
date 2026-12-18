package no.highres.audiobook.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataParsersTest {
    @Test
    fun googleBooks() {
        val body = """
            {"items":[{"volumeInfo":{"title":"The Hobbit","subtitle":"Or There and Back Again",
            "authors":["J. R. R. Tolkien"],"publishedDate":"1937-09-21",
            "imageLinks":{"thumbnail":"http://books.google.com/x?id=1&edge=curl&zoom=1"}}},
            {"volumeInfo":{}}]}
        """.trimIndent()
        assertEquals(
            listOf(
                MetadataMatch(
                    "The Hobbit: Or There and Back Again",
                    "J. R. R. Tolkien",
                    "https://books.google.com/x?id=1&zoom=1",
                    MetadataMatch.Source.GOOGLE_BOOKS,
                    "1937"
                )
            ),
            MetadataParsers.googleBooks(body)
        )
    }

    @Test
    fun itunes() {
        val body = """
            {"resultCount":1,"results":[{"wrapperType":"audiobook","artistName":"J.R.R. Tolkien",
            "collectionName":"The Hobbit (Unabridged)","artworkUrl100":"https://is1.mzstatic.com/a/100x100bb.jpg",
            "releaseDate":"2012-09-18T07:00:00Z"}]}
        """.trimIndent()
        assertEquals(
            listOf(
                MetadataMatch(
                    "The Hobbit (Unabridged)",
                    "J.R.R. Tolkien",
                    "https://is1.mzstatic.com/a/600x600bb.jpg",
                    MetadataMatch.Source.ITUNES,
                    "2012"
                )
            ),
            MetadataParsers.itunes(body)
        )
    }

    @Test
    fun openLibrary() {
        val body = """
            {"numFound":1,"docs":[{"title":"The Hobbit","author_name":["J.R.R. Tolkien"],
            "cover_i":14627509,"first_publish_year":1937}]}
        """.trimIndent()
        assertEquals(
            listOf(
                MetadataMatch(
                    "The Hobbit",
                    "J.R.R. Tolkien",
                    "https://covers.openlibrary.org/b/id/14627509-L.jpg",
                    MetadataMatch.Source.OPEN_LIBRARY,
                    "1937"
                )
            ),
            MetadataParsers.openLibrary(body)
        )
    }

    @Test
    fun genresComeFromEachCatalogue() {
        val google =
            """{"items":[{"volumeInfo":{"title":"Dune","categories":["Fiction / Science Fiction / General"]}}]}"""
        assertEquals("Fiction / Science Fiction / General", MetadataParsers.googleBooks(google).single().genre)
        val itunes = """{"results":[{"collectionName":"Dune","primaryGenreName":"Sci-Fi & Fantasy"}]}"""
        assertEquals("Sci-Fi & Fantasy", MetadataParsers.itunes(itunes).single().genre)
        val openLibrary = """{"docs":[{"title":"Dune","subject":["Science fiction","Fiction","science fiction"]}]}"""
        assertEquals("Science fiction, Fiction", MetadataParsers.openLibrary(openLibrary).single().genre)
        val none = """{"docs":[{"title":"Dune"}]}"""
        assertEquals(null, MetadataParsers.openLibrary(none).single().genre)
    }

    @Test
    fun theMostTrustedCatalogueGivesTheGenre() {
        fun m(source: MetadataMatch.Source, genre: String?) = MetadataMatch("T", "A", null, source, genre = genre)
        val matches = listOf(
            m(MetadataMatch.Source.OPEN_LIBRARY, "Fantasy"),
            m(MetadataMatch.Source.ITUNES, "Sci-Fi & Fantasy"),
            m(MetadataMatch.Source.GOOGLE_BOOKS, null)
        )
        assertEquals("Sci-Fi & Fantasy", GenreFill.pick(matches))
        assertEquals("", GenreFill.pick(listOf(m(MetadataMatch.Source.GOOGLE_BOOKS, null))))
        assertEquals("", GenreFill.pick(emptyList()))
    }

    @Test
    fun errorsGiveEmptyLists() {
        assertEquals(emptyList<MetadataMatch>(), MetadataParsers.googleBooks("""{"error":{"code":429}}"""))
    }
}
