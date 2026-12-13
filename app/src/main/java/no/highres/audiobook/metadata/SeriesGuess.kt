package no.highres.audiobook.metadata

/**
 * Reads a series and its number out of a catalogue title, the way shops write them:
 * "The Way of Kings: The Stormlight Archive, Book 1", "Leviathan Wakes (The Expanse, #1)",
 * "Discworld Book 3 - Equal Rites" or "Dune: Dune Chronicles 1". Pure, so it is unit tested.
 */
object SeriesGuess {
    data class Result(val title: String, val series: String?, val number: Double?)

    private const val WORD_NUMBERS = "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
    private const val NUM = """(\d{1,3}(?:[.,]\d{1,2})?|$WORD_NUMBERS)"""
    private const val MARK = """(?:#\s*|book\s+|bk\.?\s*|volume\s+|vol\.?\s*|part\s+|no\.?\s*)"""
    private val options = setOf(RegexOption.IGNORE_CASE)

    /** "Title (Series, #3)", "Title [Series Book 3]". */
    private val inBrackets = Regex("""^(.+?)\s*[(\[]\s*(.+?),?\s+$MARK$NUM\s*[)\]]\s*$""", options)

    /** "Title: Series, Book 3", "Title - Series #3". */
    private val afterTitle = Regex("""^(.+?)\s*(?::|\s[-–—]\s)\s*(.+?),?\s+$MARK$NUM\s*$""", options)

    /** "Series, Book 3: Title", "Series #3 - Title". */
    private val beforeTitle = Regex("""^(.+?),?\s+$MARK$NUM\s*(?::|\s[-–—]\s)\s*(.+)$""", options)

    private val words = listOf(
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"
    )

    fun parse(title: String): Result {
        val t = title.trim()
        inBrackets.matchEntire(t)?.let { m ->
            return found(m.groupValues[1], m.groupValues[2], m.groupValues[3]) ?: Result(t, null, null)
        }
        afterTitle.matchEntire(t)?.let { m ->
            found(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        beforeTitle.matchEntire(t)?.let { m ->
            found(m.groupValues[3], m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        return Result(t, null, null)
    }

    private fun found(title: String, series: String, number: String): Result? {
        val cleanTitle = title.trim().trimEnd(':', '-', '–', '—', ',').trim()
        val cleanSeries = series.trim().trimEnd(',').trim()
        val n = numberOf(number) ?: return null
        // A "series" that is just a word like "Book" or longer than the title part is more likely a subtitle.
        if (cleanTitle.isEmpty() || cleanSeries.length < 2 || cleanSeries.length > MAX_SERIES_LENGTH) return null
        return Result(cleanTitle, cleanSeries, n)
    }

    private fun numberOf(text: String): Double? {
        val lower = text.lowercase()
        val word = words.indexOf(lower)
        if (word >= 0) return (word + 1).toDouble()
        return lower.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < MAX_NUMBER }
    }

    private const val MAX_SERIES_LENGTH = 60
    private const val MAX_NUMBER = 1000.0
}
