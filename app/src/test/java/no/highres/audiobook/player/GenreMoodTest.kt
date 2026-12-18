package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenreMoodTest {
    @Test
    fun catalogueGenresMapToMoods() {
        assertEquals(Ambience.SCI_FI, GenreMood.moodFor("Fiction / Science Fiction / Space Opera"))
        assertEquals(Ambience.SCI_FI, GenreMood.moodFor("Sci-Fi & Fantasy"))
        assertEquals(Ambience.FANTASY, GenreMood.moodFor("Fiction / Fantasy / Epic"))
        assertEquals(Ambience.THRILLER, GenreMood.moodFor("Mysteries & Thrillers"))
        assertEquals(Ambience.THRILLER, GenreMood.moodFor("Horror"))
        assertEquals(Ambience.MYSTERY, GenreMood.moodFor("Fiction / Mystery & Detective / General"))
        assertEquals(Ambience.FOREST, GenreMood.moodFor("Nature"))
        assertEquals(Ambience.CALM, GenreMood.moodFor("Romance"))
        assertEquals(Ambience.CALM, GenreMood.moodFor("Humor"))
        assertEquals(Ambience.DRAMA, GenreMood.moodFor("Fiction / Literary"))
        assertEquals(Ambience.DRAMA, GenreMood.moodFor("Historical Fiction"))
    }

    @Test
    fun firstRowWins() {
        assertEquals(Ambience.SCI_FI, GenreMood.moodFor("Science fiction thriller"))
        assertEquals(Ambience.THRILLER, GenreMood.moodFor("Crime mystery"))
    }

    @Test
    fun wordsMatchWholeNotInside() {
        // "epicurean" must not count as "epic", nor "spacey" as "space".
        assertNull(GenreMood.moodFor("Cooking / Epicurean"))
        assertNull(GenreMood.moodFor("Spacey"))
    }

    @Test
    fun otherGenresGetNothing() {
        assertNull(GenreMood.moodFor("Biography & Autobiography"))
        assertNull(GenreMood.moodFor("Business & Economics"))
        assertNull(GenreMood.moodFor("Fiction"))
        assertNull(GenreMood.moodFor(""))
        assertNull(GenreMood.moodFor(null))
    }
}
