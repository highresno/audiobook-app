package no.highres.audiobook.metadata

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookDao

/**
 * Looks up the genre of books that have none yet (new imports, and books from before genres were kept), for
 * Automatic ambience (ADR 0008). A book whose catalogues give no genre gets "" so it isn't asked again; one that
 * couldn't be looked up (offline) stays empty-handed and is tried at the next start.
 */
class GenreFill(private val books: BookDao, private val search: MetadataSearch) {
    private val lock = Mutex()

    /** Every book without a genre, one at a time. */
    suspend fun fillAll() = lock.withLock {
        for (b in books.withoutGenre()) {
            if (!fill(b)) return@withLock
            delay(PAUSE_MS)
        }
    }

    /** One book, right after it is imported. */
    suspend fun fillOne(id: String) = lock.withLock {
        books.get(id)?.takeIf { it.genre == null }?.let { fill(it) }
    }

    /** False when no catalogue could be reached, so the rest can wait for the next try. */
    private suspend fun fill(b: Book): Boolean {
        val matches = try {
            search.search(b.title, b.author)
        } catch (e: MetadataSearch.Unreachable) {
            return false
        } catch (e: Exception) {
            Log.w(TAG, "Genre lookup failed for ${b.id}", e)
            return true
        }
        books.setGenre(b.id, pick(matches))
        return true
    }

    companion object {
        private const val TAG = "GenreFill"

        /** A short pause between lookups, to be gentle with the free catalogues. */
        private const val PAUSE_MS = 1_500L

        /** The most trusted catalogue's genre (results come Google, Apple, Open Library), or "" for none. */
        fun pick(matches: List<MetadataMatch>): String = MetadataMatch.Source.entries
            .firstNotNullOfOrNull { source -> matches.firstOrNull { it.source == source && it.genre != null }?.genre }
            ?: ""
    }
}
