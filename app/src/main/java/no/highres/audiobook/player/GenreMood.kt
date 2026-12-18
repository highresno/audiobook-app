package no.highres.audiobook.player

/**
 * Picks a music mood from a book's genre for Automatic ambience. The first row with a matching word wins, so a
 * "Science fiction thriller" is Sci-fi. A genre that fits no row (non-fiction, biography…) gets nothing: wrong
 * ambience is worse than none.
 */
object GenreMood {
    private val rows: List<Pair<List<String>, Ambience>> = listOf(
        listOf("science fiction", "sci-fi", "scifi", "space", "cyberpunk", "dystopia", "dystopian") to Ambience.SCI_FI,
        listOf("fantasy", "magic", "dragons", "epic") to Ambience.FANTASY,
        listOf("horror", "thriller", "thrillers", "suspense", "crime") to Ambience.THRILLER,
        listOf("mystery", "mysteries", "detective", "detectives", "noir", "whodunit") to Ambience.MYSTERY,
        listOf("nature", "outdoors", "wilderness") to Ambience.FOREST,
        listOf("romance", "feel-good", "feel good", "humor", "humour", "humorous", "cozy", "cosy") to Ambience.CALM,
        listOf("drama", "literary", "historical fiction", "family saga", "fiction / war") to Ambience.DRAMA
    )

    fun moodFor(genre: String?): Ambience? {
        val text = genre?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val words = text.split(Regex("[^a-z0-9-]+")).filter { it.isNotEmpty() }.toSet()
        return rows.firstOrNull { (keys, _) ->
            keys.any { key -> if (' ' in key) text.contains(key) else key in words }
        }?.second
    }
}
