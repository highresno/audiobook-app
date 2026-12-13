package no.highres.audiobook.importer

/** A chapter before it is stored. Times are relative to the whole book. */
data class PlannedChapter(val title: String, val startMs: Long, val endMs: Long, val fileIndex: Int)

/** A chapter mark found inside one file, relative to that file. */
data class FileChapterMark(val title: String, val startMs: Long)

/** What the importer knows about one audio file. */
data class ImportedFile(val name: String, val durationMs: Long, val marks: List<FileChapterMark> = emptyList())

object ChapterPlan {
    /**
     * Builds book chapters. Files with embedded chapter marks keep them; files without get one chapter each,
     * named from the file name. [chapterName] names an untitled chapter by its number (1-based); the app passes
     * its own string.
     */
    fun build(files: List<ImportedFile>, chapterName: (Int) -> String = ::defaultChapterName): List<PlannedChapter> {
        val out = mutableListOf<PlannedChapter>()
        var offset = 0L
        files.forEachIndexed { index, file ->
            val marks = file.marks
                // An unknown length (0) keeps every mark: the player measures the file later.
                .filter { it.startMs >= 0 && (file.durationMs <= 0 || it.startMs < file.durationMs) }
                .sortedBy { it.startMs }
                .distinctBy { it.startMs }
            if (marks.isEmpty()) {
                out += PlannedChapter(titleFromFileName(file.name), offset, offset + file.durationMs, index)
            } else {
                // Encoders often put the first mark a moment after 0; that is the start, not a tiny extra chapter.
                val withStart = when {
                    marks.first().startMs <= FIRST_MARK_TOLERANCE_MS ->
                        listOf(marks.first().copy(startMs = 0)) + marks.drop(1)

                    else -> listOf(FileChapterMark(titleFromFileName(file.name), 0)) + marks
                }
                withStart.forEachIndexed { k, m ->
                    val end = if (k + 1 <
                        withStart.size
                    ) {
                        withStart[k + 1].startMs
                    } else {
                        maxOf(m.startMs, file.durationMs)
                    }
                    out += PlannedChapter(
                        m.title.ifBlank { chapterName(out.size + 1) },
                        offset + m.startMs,
                        offset + end,
                        index
                    )
                }
            }
            offset += file.durationMs
        }
        return out
    }

    /**
     * The book's title at import. A folder is a book, so its album tag or its own name beats the first track's
     * title ("01 Chapter One"); a single file uses its album, then its title tag, then its file name.
     */
    fun bookTitle(album: String?, trackTitle: String?, folderName: String?, fileName: String): String {
        val fromTags = album?.takeIf { it.isNotBlank() }
        return if (folderName != null) {
            fromTags ?: folderName.takeIf { it.isNotBlank() } ?: trackTitle?.takeIf { it.isNotBlank() }
                ?: titleFromFileName(fileName)
        } else {
            fromTags ?: trackTitle?.takeIf { it.isNotBlank() } ?: titleFromFileName(fileName)
        }
    }

    /** A first chapter mark this close to 0 counts as the start of the file. */
    const val FIRST_MARK_TOLERANCE_MS = 1_500L

    /** "03 - The Long Road.mp3" -> "The Long Road". Falls back to the bare name. */
    fun titleFromFileName(name: String): String {
        val base = name.substringBeforeLast('.')
        val stripped = base.replace(Regex("^[\\s\\d._-]+"), "").trim()
        return stripped.ifEmpty { base.trim() }
    }
}

/** For tests; the app names chapters from its own strings. */
internal fun defaultChapterName(number: Int): String = "Chapter $number"
