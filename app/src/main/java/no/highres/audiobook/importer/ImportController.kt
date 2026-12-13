package no.highres.audiobook.importer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState

    /** [findingChapters]: the files are copied, and a long file is being read to find its chapters. */
    data class Copying(val progress: Float, val findingChapters: Boolean = false) : ImportState

    /** Import finished. The UI opens the edit sheet so the user can confirm details. */
    data class Done(val bookId: String, val existing: Boolean) : ImportState

    data class Failed(val reason: Reason) : ImportState

    enum class Reason { NO_AUDIO, NO_SPACE, ERROR }
}

/** Runs one import at a time and keeps its progress across screen changes. */
class ImportController(
    private val importer: BookImporter,
    private val scope: CoroutineScope,
    /** Keeps the app alive while copying (see [ImportService]). */
    private val keepAlive: () -> Unit,
    private val onImported: (String) -> Unit
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(source: ImportSource) {
        if (job?.isActive == true) return
        _state.value = ImportState.Copying(0f)
        keepAlive()
        job = scope.launch {
            _state.value = try {
                val outcome = importer.import(
                    source,
                    onProgress = { p -> _state.value = ImportState.Copying(p) },
                    onFindingChapters = { p -> _state.value = ImportState.Copying(p, findingChapters = true) }
                )
                when (outcome) {
                    is ImportOutcome.Imported -> {
                        onImported(outcome.bookId)
                        ImportState.Done(outcome.bookId, existing = false)
                    }

                    is ImportOutcome.AlreadyInLibrary -> ImportState.Done(outcome.bookId, existing = true)

                    ImportOutcome.NoAudio -> ImportState.Failed(ImportState.Reason.NO_AUDIO)

                    ImportOutcome.NotEnoughSpace -> ImportState.Failed(ImportState.Reason.NO_SPACE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportState.Failed(if (isOutOfSpace(e)) ImportState.Reason.NO_SPACE else ImportState.Reason.ERROR)
            } catch (_: OutOfMemoryError) {
                ImportState.Failed(ImportState.Reason.ERROR)
            }
        }
    }

    /** The phone ran out of storage while copying (ENOSPC), as opposed to a damaged or unreadable file. */
    private fun isOutOfSpace(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.take(MAX_CAUSES).any { t ->
            val m = t.message.orEmpty()
            m.contains("ENOSPC") || m.contains("No space left", ignoreCase = true)
        }

    fun isRunning(): Boolean = job?.isActive == true

    fun cancel() {
        job?.cancel()
        _state.value = ImportState.Idle
    }

    fun clear() {
        if (job?.isActive != true) _state.value = ImportState.Idle
    }

    private companion object {
        const val MAX_CAUSES = 8
    }
}
