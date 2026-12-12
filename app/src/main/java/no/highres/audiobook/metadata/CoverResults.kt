package no.highres.audiobook.metadata

/** Turns what the sources answered into the covers shown by "Search the web". Pure, so it is unit tested. */
object CoverResults {
    const val MAX_COVERS = 30

    /**
     * Takes turns between the sources, so the first row shows a cover from each, keeps only matches with a cover,
     * and shows each cover address once.
     */
    fun merge(sources: List<List<MetadataMatch>>): List<MetadataMatch> {
        val withCovers = sources.map { list -> list.filter { !it.coverUrl.isNullOrBlank() } }
        val longest = withCovers.maxOfOrNull { it.size } ?: 0
        val seen = HashSet<String>()
        val out = mutableListOf<MetadataMatch>()
        for (i in 0 until longest) {
            for (list in withCovers) {
                val m = list.getOrNull(i) ?: continue
                if (seen.add(m.coverUrl!!)) out += m
            }
        }
        return out.take(MAX_COVERS)
    }
}
