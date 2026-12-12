package no.highres.audiobook.ui

/** Screens that are not the player read only this much of the engine, so they don't redraw on every tick. */
data class LiveItem(val id: String, val playing: Boolean, val positionMs: Long)

/** What a book page needs of the player while its book is loaded. */
data class LiveBook(val playing: Boolean, val positionMs: Long, val chapterIndex: Int)

/** Positions shown outside the player ("3h left") move in steps this big. */
const val LIVE_STEP_MS = 10_000L
