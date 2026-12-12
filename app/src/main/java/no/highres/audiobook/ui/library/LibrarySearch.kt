package no.highres.audiobook.ui.library

import java.text.Normalizer

/**
 * Library search: every word typed must appear in the title, author or series, ignoring case and accents, so
 * "bronte jane" finds "Jane Eyre" by Charlotte Brontë.
 */
object LibrarySearch {
    private val marks = Regex("\\p{Mn}+")
    private val spaces = Regex("\\s+")

    /** Letters that are not a base letter plus an accent, so NFD alone would keep them apart. */
    private val folds = mapOf('ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'đ' to "d", 'ł' to "l")

    fun normalize(text: String): String {
        val plain = marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()
        return buildString(plain.length) { plain.forEach { ch -> append(folds[ch] ?: ch) } }
    }

    fun matches(query: String, vararg fields: String?): Boolean {
        val words = normalize(query).split(spaces).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = fields.filterNotNull().joinToString(" ") { normalize(it) }
        return words.all { haystack.contains(it) }
    }
}
