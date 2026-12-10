package no.highres.audiobook.metadata

/** A proposal for a book's details from an online catalogue. */
data class MetadataMatch(
    val title: String,
    val author: String,
    val coverUrl: String?,
    val source: Source,
    val year: String? = null
) {
    enum class Source(
        val label: String
    ) {
        GOOGLE_BOOKS("Google Books"),
        ITUNES("Apple Books"),
        OPEN_LIBRARY("Open Library")
    }
}
