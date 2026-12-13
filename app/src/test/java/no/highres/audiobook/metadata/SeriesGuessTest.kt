package no.highres.audiobook.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesGuessTest {
    private fun guess(title: String) = SeriesGuess.parse(title)

    @Test
    fun `a series after the title, the way Apple Books writes it`() {
        assertEquals(
            SeriesGuess.Result("The Way of Kings", "The Stormlight Archive", 1.0),
            guess("The Way of Kings: The Stormlight Archive, Book 1")
        )
    }

    @Test
    fun `a series in brackets, the way Goodreads and Open Library write it`() {
        assertEquals(
            SeriesGuess.Result("Leviathan Wakes", "The Expanse", 1.0),
            guess("Leviathan Wakes (The Expanse, #1)")
        )
        assertEquals(SeriesGuess.Result("Novella", "Saga", 2.5), guess("Novella [Saga #2.5]"))
    }

    @Test
    fun `a series before the title`() {
        assertEquals(SeriesGuess.Result("Equal Rites", "Discworld", 3.0), guess("Discworld Book 3 - Equal Rites"))
        assertEquals(
            SeriesGuess.Result("Harry Potter and the Philosopher's Stone", "Harry Potter", 1.0),
            guess("Harry Potter, Book One: Harry Potter and the Philosopher's Stone")
        )
    }

    @Test
    fun `a plain title or a subtitle without a number stays as it is`() {
        assertEquals(SeriesGuess.Result("Dune", null, null), guess("Dune"))
        assertEquals(
            SeriesGuess.Result("Sapiens: A Brief History of Humankind", null, null),
            guess("Sapiens: A Brief History of Humankind")
        )
        assertEquals(SeriesGuess.Result("Catch-22", null, null), guess("Catch-22"))
        assertEquals(SeriesGuess.Result("1984", null, null), guess("1984"))
    }

    @Test
    fun `a number with a comma reads as a decimal`() {
        assertEquals(2.5, guess("Title (Series, #2,5)").number!!, 0.0)
    }
}
