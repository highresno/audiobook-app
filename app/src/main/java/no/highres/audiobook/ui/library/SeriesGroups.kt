package no.highres.audiobook.ui.library

/**
 * The "By series" view: one group per series, series in alphabetical order (ignoring case and accents), and the
 * books of a series by their number, books without a number last. Pure, so it is unit tested.
 */
object SeriesGroups {
    class Group<T>(val series: String, val books: List<T>)

    fun <T> of(
        books: List<T>,
        series: (T) -> String?,
        index: (T) -> Double?,
        title: (T) -> String
    ): List<Group<T>> = books
        .mapNotNull { b -> series(b)?.trim()?.takeIf { it.isNotEmpty() }?.let { it to b } }
        .groupBy({ it.first }, { it.second })
        .map { (name, list) ->
            Group(name, list.sortedWith(compareBy<T>({ index(it) ?: Double.MAX_VALUE }, { title(it).lowercase() })))
        }
        .sortedBy { LibrarySearch.normalize(it.series) }
}
