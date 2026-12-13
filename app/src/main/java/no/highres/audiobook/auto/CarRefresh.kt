package no.highres.audiobook.auto

import no.highres.audiobook.data.Book

/**
 * What the car's lists show of a book, so they are refreshed when that changes and not on every five-second
 * position save. Progress counts in whole minutes.
 */
object CarRefresh {
    data class BookRow(
        val id: String,
        val title: String,
        val author: String,
        val coverPath: String?,
        val storage: String,
        val status: String,
        val minute: Long,
        val lastPlayedAt: Long?
    )

    fun bookRows(books: List<Book>): List<BookRow> = books.map {
        BookRow(
            it.id,
            it.title,
            it.author,
            it.coverPath,
            it.storage.name,
            it.status.name,
            it.positionMs / MINUTE_MS,
            it.lastPlayedAt?.let { t -> t / MINUTE_MS }
        )
    }

    private const val MINUTE_MS = 60_000L
}
