package no.highres.audiobook.ui.podcasts

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.data.Episode
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.favourites.FavouriteRow

/**
 * Played, download and favourite: the same rows in an episode's sheet and in the player's More. [e] as it is now,
 * so Undo can put its place back.
 */
@Composable
fun EpisodeStateRows(e: Episode, played: Boolean, playing: Boolean, onDone: () -> Unit) {
    val container = LocalContainer.current
    ListRow(
        stringResource(if (played) R.string.mark_unplayed else R.string.mark_played),
        icon = R.drawable.ic_circle_check,
        onClick = {
            container.appScope.launch { container.setEpisodePlayed(e.id, !played) }
            container.toasts.show(
                Toast(
                    if (played) R.string.toast_marked_unplayed else R.string.toast_marked_played,
                    text = e.title,
                    undo = { container.restoreEpisode(e) }
                )
            )
            onDone()
        }
    )
    when (e.download) {
        DownloadState.NONE -> ListRow(
            stringResource(R.string.download_episode),
            icon = R.drawable.ic_download,
            onClick = {
                container.podcasts.download(e.id)
                onDone()
            }
        )

        DownloadState.QUEUED, DownloadState.DOWNLOADING -> ListRow(
            stringResource(R.string.cancel_download),
            icon = R.drawable.ic_x,
            onClick = {
                container.appScope.launch { container.podcasts.removeDownload(e.id) }
                onDone()
            }
        )

        // The file can't go while it plays; a paused episode in the player streams from the same place after.
        DownloadState.DONE -> if (playing) {
            ListRow(stringResource(R.string.downloaded), icon = R.drawable.ic_circle_check)
        } else {
            ListRow(
                stringResource(R.string.remove_download),
                icon = R.drawable.ic_trash,
                onClick = {
                    container.appScope.launch { container.removeEpisodeDownload(e.id) }
                    onDone()
                }
            )
        }
    }
    FavouriteRow(e.id, e.title, e.favouritedAt, onDone = onDone)
}
