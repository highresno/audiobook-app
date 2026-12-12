package no.highres.audiobook.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerItemsTest {
    private val files = listOf("book1/0", "book1/1")

    @Test
    fun sameFilesInThePlayerAreSkipped() {
        assertTrue(PlayerItems.alreadyLoaded("book1", files, files))
    }

    @Test
    fun anEmptyPlayerIsNeverSkippedEvenWhenTheEngineKnowsTheItem() {
        // A cold-start resume: the engine set the item, but the player holds nothing yet.
        assertFalse(PlayerItems.alreadyLoaded("book1", files, emptyList()))
    }

    @Test
    fun aDifferentItemOrNoItemIsLoaded() {
        assertFalse(PlayerItems.alreadyLoaded("book2", files, files))
        assertFalse(PlayerItems.alreadyLoaded(null, files, files))
    }

    @Test
    fun partOfTheFilesOrAnEmptyRequestIsLoaded() {
        assertFalse(PlayerItems.alreadyLoaded("book1", files, listOf("book1/0")))
        assertFalse(PlayerItems.alreadyLoaded("book1", emptyList(), files))
    }

    @Test
    fun anIdThatOnlySharesAPrefixDoesNotCount() {
        assertFalse(PlayerItems.alreadyLoaded("book1", listOf("book10/0"), listOf("book10/0")))
    }
}
