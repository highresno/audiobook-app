package no.highres.audiobook.update

/** What the updater is doing, for the You tab. */
sealed interface UpdateState {
    /** This build does not update itself (local or pull request build). */
    data object Off : UpdateState

    data object Idle : UpdateState

    data object Checking : UpdateState

    data class UpToDate(val checkedAt: Long) : UpdateState

    /** The chosen channel has never published a build (stable stays empty until main is released). */
    data class NoReleaseYet(val checkedAt: Long) : UpdateState

    data class Available(val update: AvailableUpdate) : UpdateState

    data class Downloading(val update: AvailableUpdate, val fraction: Float) : UpdateState

    data class Ready(val update: AvailableUpdate) : UpdateState

    data class Installing(val update: AvailableUpdate) : UpdateState

    data class Failed(val update: AvailableUpdate?) : UpdateState
}
