package no.highres.audiobook.drive

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

/**
 * Turns the library's backup key into "back up now" signals.
 *
 * Room re-emits a query on every write to its table, even when the rows it returns are the same. Position saves
 * write the books table every few seconds while listening, so without [distinctUntilChanged] each save would
 * schedule another library.json upload. The first value is skipped when [firstIsSaved] says it was already
 * backed up; a change made just before the app was closed last time is then still caught.
 */
@OptIn(FlowPreview::class)
fun <T> Flow<T>.backupTriggers(debounceMs: Long, firstIsSaved: suspend (T) -> Boolean = { true }): Flow<T> =
    distinctUntilChanged()
        .withIndex()
        .filter { (i, value) -> i > 0 || !firstIsSaved(value) }
        .map { it.value }
        .debounce(debounceMs)

/** A fingerprint of a backup key that stays the same from one run of the app to the next. */
fun backupFingerprint(key: Any?): String {
    // SHA-256 rather than a 32-bit hash: two different libraries with the same fingerprint would silently skip
    // a backup that was needed.
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(key.toString().toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}
