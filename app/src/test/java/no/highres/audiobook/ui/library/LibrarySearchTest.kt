package no.highres.audiobook.ui.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {
    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(LibrarySearch.matches("   ", "Dune", "Frank Herbert"))
    }

    @Test
    fun ignoresCaseAndAccents() {
        assertTrue(LibrarySearch.matches("bronte", "Jane Eyre", "Charlotte Brontë"))
        assertTrue(LibrarySearch.matches("NESBØ", "Snømannen", "Jo Nesbø"))
        assertTrue(LibrarySearch.matches("snomannen", "Snømannen", "Jo Nesbø"))
        assertTrue(LibrarySearch.matches("aeroskobing", "Ærøskøbing", null))
    }

    @Test
    fun everyWordMustMatchSomewhere() {
        assertTrue(LibrarySearch.matches("jane bronte", "Jane Eyre", "Charlotte Brontë"))
        assertFalse(LibrarySearch.matches("jane austen", "Jane Eyre", "Charlotte Brontë"))
    }

    @Test
    fun searchesTheSeriesToo() {
        assertTrue(LibrarySearch.matches("expanse", "Leviathan Wakes", "James S. A. Corey", "The Expanse"))
        assertFalse(LibrarySearch.matches("expanse", "Leviathan Wakes", "James S. A. Corey", null))
    }
}
