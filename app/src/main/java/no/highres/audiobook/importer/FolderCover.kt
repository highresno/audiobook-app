package no.highres.audiobook.importer

/**
 * The cover image an MP3 folder ships with, such as cover.jpg or folder.jpg, picked from the folder's file paths.
 * Pure, so it is unit tested. Used when the audio itself has no picture.
 */
object FolderCover {
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    /** Names that mean "this is the cover", best first. */
    private val COVER_NAMES = listOf("cover", "folder", "front", "albumart", "album")

    /** The best cover among [paths] (relative paths like "cd1/cover.jpg"), or null when there is none. */
    fun pick(paths: List<String>): String? {
        val images = paths.filter { it.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS }
        if (images.isEmpty()) return null
        fun base(path: String) = path.substringAfterLast('/').substringBeforeLast('.').lowercase()
        fun depth(path: String) = path.count { it == '/' }
        val named = images
            .mapNotNull { p ->
                val rank = COVER_NAMES.indexOfFirst { n -> base(p) == n || base(p).startsWith(n) }
                if (rank < 0) null else Triple(p, rank, depth(p))
            }
            .minWithOrNull(compareBy<Triple<String, Int, Int>>({ it.third }, { it.second }, { it.first }))
        if (named != null) return named.first
        // A folder with exactly one image at its top is that book's cover, whatever it is called.
        return images.filter { depth(it) == 0 }.singleOrNull()
    }
}
