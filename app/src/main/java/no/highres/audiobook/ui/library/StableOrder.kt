package no.highres.audiobook.ui.library

/**
 * Keeps the library's order still while it is on screen. The database sorts by last played, and that time moves
 * every few seconds while listening, so without this the tile under the listener's finger could jump to the top.
 * Items already shown keep their places; new ones come first, in the database's order. The fresh order is used
 * again the next time the screen opens.
 */
object StableOrder {
    fun <T> keep(previous: List<String>, fresh: List<T>, id: (T) -> String): List<T> {
        if (previous.isEmpty()) return fresh
        val place = HashMap<String, Int>(previous.size * 2)
        previous.forEachIndexed { i, key -> place[key] = i }
        val (shown, added) = fresh.partition { id(it) in place }
        return added + shown.sortedBy { place.getValue(id(it)) }
    }
}
