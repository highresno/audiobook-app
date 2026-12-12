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
     * named from the file name.
     */
    fun build(files: List<ImportedFile>): List<PlannedChapter> {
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
                val withStart = if (marks.first().startMs > 0) {
                    listOf(FileChapterMark(titleFromFileName(file.name), 0)) + marks
                } else {
                    marks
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
                        m.title.ifBlank { "Chapter ${out.size + 1}" },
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

    /** "03 - The Long Road.mp3" -> "The Long Road". Falls back to the bare name. */
    fun titleFromFileName(name: String): String {
        val base = name.substringBeforeLast('.')
        val stripped = base.replace(Regex("^[\\s\\d._-]+"), "").trim()
        return stripped.ifEmpty { base.trim() }
    }
}
