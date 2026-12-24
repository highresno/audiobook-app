package no.highres.audiobook.importer

/**
 * Splits a picked folder's audio into books. A folder of MP3s is one book, also when it is split over "CD1" and
 * "CD2"; subfolders that are books of their own, or several whole M4B files side by side, are several. When in doubt
 * it stays one book, as an import that splits a book's chapters apart is worse than one that needs a second try.
 * Pure, so it is unit tested.
 */
object BookGrouping {
    /** [path] is relative to the picked folder, such as "Dune/CD1/01.mp3". */
    data class Entry(val path: String, val sizeBytes: Long)

    /** One book: the folder it came from ("" is the picked folder itself) and its files. */
    data class Group(val folder: String, val paths: List<String>)

    private const val DISC_WORDS = "cd|disc|disk|dvd|part|pt|side|tape|del|skive"
    private const val NUMBER_WORDS = "one|two|three|four|five|six|seven|eight|nine|ten|[ivx]{1,4}|[a-h]"

    /** A disc's number: digits right after the word ("CD1"), or letters only after a gap, as "Party" is a title. */
    private const val DISC_NUMBER = "(?:[\\s._-]*\\d{1,3}|[\\s._-]+(?:$NUMBER_WORDS))"

    /** A folder that is only a disc or part of the book above it: "CD1", "Disc 2", "Part three", "02". */
    private val DISC_FOLDER = Regex("(?i)^(?:(?:$DISC_WORDS)$DISC_NUMBER|\\d{1,2})$")

    /** The disc at the end of a folder's own name: "Dune - CD1", "Dune (Disc 2)". */
    private val DISC_ENDING = Regex("(?i)[\\s._-]*[(\\[]?\\b(?:$DISC_WORDS)$DISC_NUMBER[)\\]]?$")

    /** A file that says which part it is before its name: "01 - The Shire", "Part one - The Shire". */
    private val NUMBERED = Regex("(?i)^\\W*(?:(?:$DISC_WORDS)$DISC_NUMBER|\\d{1,3})\\b.*")

    /** Under about an hour of audio, a file is more likely a chapter than a whole book. */
    const val WHOLE_BOOK_BYTES = 40L * 1024 * 1024

    /** Numbered files are mostly one book's chapters, unless each is hours long: then it is a numbered series. */
    const val WHOLE_NUMBERED_BOOK_BYTES = 150L * 1024 * 1024

    fun split(entries: List<Entry>): List<Group> = entries
        .groupBy { bookFolder(it.path.substringBeforeLast('/', "")) }
        .flatMap { (folder, files) -> wholeBooks(folder, files) ?: listOf(Group(folder, files.map { it.path })) }

    /** The folder a disc folder belongs to: "Dune/CD1" is "Dune", and "Dune CD1" is "Dune". */
    private fun bookFolder(folder: String): String {
        var parts = folder.split('/').filter { it.isNotEmpty() }
        while (parts.isNotEmpty() && DISC_FOLDER.matches(parts.last().trim())) parts = parts.dropLast(1)
        if (parts.isEmpty()) return ""
        val own = parts.last().replace(DISC_ENDING, "").trim()
        return (parts.dropLast(1) + own.ifEmpty { parts.last() }).joinToString("/")
    }

    /** One book per M4B, when a folder holds several that are each a whole book; else null. */
    private fun wholeBooks(folder: String, files: List<Entry>): List<Group>? {
        if (files.size < 2 || files.any { !it.path.endsWith(".m4b", ignoreCase = true) }) return null
        val numbered = files.any { NUMBERED.matches(it.path.substringAfterLast('/')) }
        val wholeBook = if (numbered) WHOLE_NUMBERED_BOOK_BYTES else WHOLE_BOOK_BYTES
        if (files.any { it.sizeBytes < wholeBook }) return null
        // "Dune 1.m4b" and "Dune 2.m4b" may be two halves of one book: names that only differ in numbers stay together.
        val names = files.map { nameWithoutNumbers(it.path) }
        if (names.distinct().size < files.size) return null
        return files.map { Group(it.path, listOf(it.path)) }
    }

    private fun nameWithoutNumbers(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
        .lowercase().replace(DISC_ENDING, "").replace(Regex("[\\d\\s._-]+"), " ").trim()
}
