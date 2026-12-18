package no.highres.audiobook.metadata

/** A proposal for a book's details from an online catalogue. */
data class MetadataMatch(
    val title: String,
    val author: String,
    val coverUrl: String?,
    val source: Source,
    val year: String? = null,
    /** A series and its number read from the catalogue's title (see [SeriesGuess]), offered with the match. */
    val series: String? = null,
    val seriesIndex: Double? = null,
    /** The catalogue's genre or subjects, for Automatic ambience; null when it gives none. */
    val genre: String? = null
) {
    companion object {
        /** A match whose title carries a series ("Title: Series, Book 2") gets it split out. */
        fun of(
            title: String,
            author: String,
            coverUrl: String?,
            source: Source,
            year: String?,
            genre: String? = null
        ): MetadataMatch {
            val g = SeriesGuess.parse(title)
            return MetadataMatch(g.title, author, coverUrl, source, year, g.series, g.number, genre)
        }
    }

    enum class Source(
        val label: String
    ) {
        GOOGLE_BOOKS("Google Books"),
        ITUNES("Apple Books"),
        OPEN_LIBRARY("Open Library")
    }
}
