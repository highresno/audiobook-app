package no.highres.audiobook.importer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState

    /**
     * [findingChapters]: the files are copied, and a long file is being read to find its chapters. [number] of
     * [total] books are being imported.
     */
    data class Copying(
        val progress: Float,
        val findingChapters: Boolean = false,
        val number: Int = 1,
        val total: Int = 1
    ) : ImportState
}

/** How one import ended, waiting for the app to show it. */
sealed interface ImportResult {
    /** The UI opens the edit sheet so the user can confirm details, or the book page when it was there already. */
    data class Done(val bookId: String, val existing: Boolean) : ImportResult

    data class Failed(val reason: Reason) : ImportResult

    enum class Reason { NO_AUDIO, NO_SPACE, ERROR }
}

/**
 * Imports books one at a time and keeps the progress across screen changes. More picked meanwhile wait their turn,
 * and a folder can hold several books.
 */
class ImportController(
    private val importer: BookImporter,
    private val scope: CoroutineScope,
    /** Keeps the app alive while copying (see [ImportService]). */
    private val keepAlive: () -> Unit,
    private val onImported: (String) -> Unit
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private val _results = MutableStateFlow<List<ImportResult>>(emptyList())

    /** Finished imports the app hasn't shown yet, oldest first. Each is shown once, then [shown] drops it. */
    val results: StateFlow<List<ImportResult>> = _results.asStateFlow()

    private val waiting = ArrayDeque<ImportSource>()
    private var job: Job? = null
    private var number = 0

    /** Counts the runs, so a cancelled one never touches the next one's state. */
    private var run = 0
    private var total = 0

    /** Adds [source] to what is being imported, and starts when nothing is. Main thread. */
    fun start(source: ImportSource) {
        waiting += source
        total++
        (_state.value as? ImportState.Copying)?.let { _state.value = it.copy(total = total) }
        if (job?.isActive == true) return
        number = 0
        total = waiting.size
        _state.value = ImportState.Copying(0f, number = 1, total = total)
        keepAlive()
        val mine = ++run
        job = scope.launch {
            try {
                while (true) importAll(waiting.removeFirstOrNull() ?: break)
            } finally {
                // Cancelled, and another started before this one had stopped: the banner is the new one's.
                if (mine == run) _state.value = ImportState.Idle
            }
        }
    }

    private suspend fun importAll(source: ImportSource) {
        val books = guarded { importer.booksIn(source) }
        if (books == null || books.isEmpty()) {
            number++
            if (books != null) _results.update { it + ImportResult.Failed(ImportResult.Reason.NO_AUDIO) }
            return
        }
        // A folder counted as one until now.
        total += books.size - 1
        for (book in books) {
            number++
            report(0f)
            val outcome = guarded {
                importer.import(
                    book,
                    onProgress = { p -> report(p) },
                    onFindingChapters = { p -> report(p, findingChapters = true) }
                )
            } ?: continue
            val result = when (outcome) {
                is ImportOutcome.Imported -> {
                    onImported(outcome.bookId)
                    ImportResult.Done(outcome.bookId, existing = false)
                }

                is ImportOutcome.AlreadyInLibrary -> ImportResult.Done(outcome.bookId, existing = true)

                ImportOutcome.NoAudio -> ImportResult.Failed(ImportResult.Reason.NO_AUDIO)

                ImportOutcome.NotEnoughSpace -> ImportResult.Failed(ImportResult.Reason.NO_SPACE)
            }
            _results.update { it + result }
        }
    }

    private fun report(progress: Float, findingChapters: Boolean = false) {
        _state.value = ImportState.Copying(progress, findingChapters, number, total)
    }

    /** Runs one step; a failure becomes a result to show, and the next book still gets its turn. */
    private suspend fun <T : Any> guarded(step: suspend () -> T): T? = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val reason = if (isOutOfSpace(e)) ImportResult.Reason.NO_SPACE else ImportResult.Reason.ERROR
        _results.update { it + ImportResult.Failed(reason) }
        null
    } catch (_: OutOfMemoryError) {
        _results.update { it + ImportResult.Failed(ImportResult.Reason.ERROR) }
        null
    }

    /** The phone ran out of storage while copying (ENOSPC), as opposed to a damaged or unreadable file. */
    private fun isOutOfSpace(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.take(MAX_CAUSES).any { t ->
            val m = t.message.orEmpty()
            m.contains("ENOSPC") || m.contains("No space left", ignoreCase = true)
        }

    fun isRunning(): Boolean = job?.isActive == true

    /** Stops the import that runs and forgets the ones waiting. Books already imported stay. */
    fun cancel() {
        waiting.clear()
        job?.cancel()
        _state.value = ImportState.Idle
    }

    /** The app has shown [result]. */
    fun shown(result: ImportResult) = _results.update { it - result }

    private companion object {
        const val MAX_CAUSES = 8
    }
}
