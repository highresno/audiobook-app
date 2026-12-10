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

    data class Copying(val progress: Float) : ImportState

    /** Import finished. The UI opens the edit sheet so the user can confirm details. */
    data class Done(val bookId: String, val existing: Boolean) : ImportState

    data class Failed(val reason: Reason) : ImportState

    enum class Reason { NO_AUDIO, ERROR }
}

/** Runs one import at a time and keeps its progress across screen changes. */
class ImportController(
    private val importer: BookImporter,
    private val scope: CoroutineScope,
    private val onImported: (String) -> Unit
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(source: ImportSource) {
        if (job?.isActive == true) return
        _state.value = ImportState.Copying(0f)
        job = scope.launch {
            _state.value = try {
                when (val r = importer.import(source) { p -> _state.value = ImportState.Copying(p) }) {
                    is ImportOutcome.Imported -> {
                        onImported(r.bookId)
                        ImportState.Done(r.bookId, existing = false)
                    }

                    is ImportOutcome.AlreadyInLibrary -> ImportState.Done(r.bookId, existing = true)

                    ImportOutcome.NoAudio -> ImportState.Failed(ImportState.Reason.NO_AUDIO)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ImportState.Failed(ImportState.Reason.ERROR)
            }
        }
    }

    fun isRunning(): Boolean = job?.isActive == true

    fun cancel() {
        job?.cancel()
        _state.value = ImportState.Idle
    }

    fun clear() {
        if (job?.isActive != true) _state.value = ImportState.Idle
    }
}
