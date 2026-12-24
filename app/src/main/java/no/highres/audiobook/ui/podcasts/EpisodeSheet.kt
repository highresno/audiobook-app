package no.highres.audiobook.ui.podcasts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Episode
import no.highres.audiobook.podcast.IntroOutro
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * One episode: what it is about, play, Up next, played state, download and favourite. Closing it counts as having
 * looked at the episode, so it is no longer new.
 */
@Composable
fun EpisodeSheet(episodeId: String, onPlay: (Episode) -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    // Read here, not taken from the list: rows round the place to whole minutes, and Undo needs the exact one.
    val stored by remember(episodeId) { container.db.podcasts().observeEpisode(episodeId) }
        .collectAsState(initial = null)
    val e = stored ?: return
    DisposableEffect(episodeId) {
        onDispose { container.podcasts.markEpisodeSeen(episodeId) }
    }
    val now by container.engine.state.collectAsState()
    val loaded = now?.takeIf { it.item.id == e.id }
    val playing = loaded?.isPlaying == true
    val positionMs = loaded?.positionMs ?: e.positionMs
    val played = loaded?.item?.finished ?: (e.played || IntroOutro.isPlayed(e.positionMs, e.durationMs))
    Sheet(onDismiss, title = e.title) {
        Text(
            listOf(dayText(e.publishedAt), e.durationMs.takeIf { it > 0 }?.let { hoursMinutes(it) }.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = Theme.type.caption,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5)
        )
        if (e.description.isNotBlank()) {
            Text(
                e.description,
                style = Theme.type.body,
                color = Theme.colors.text,
                modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s3)
            )
        }
        PrimaryButton(
            stringResource(if (playing) R.string.pause else R.string.play),
            icon = if (playing) R.drawable.ic_player_pause_filled else R.drawable.ic_player_play_filled,
            onClick = { onPlay(e) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3)
        )
        val queued by remember { container.upNext.ids }.collectAsState(initial = emptyList())
        val inUpNext = e.id in queued
        ListRow(
            stringResource(if (inUpNext) R.string.remove_from_up_next else R.string.add_to_up_next),
            icon = if (inUpNext) R.drawable.ic_playlist else R.drawable.ic_playlist_add,
            onClick = {
                container.appScope.launch { container.upNext.toggle(e.id) }
                onDismiss()
            }
        )
        EpisodeStateRows(e.copy(positionMs = positionMs), played, playing, onDone = onDismiss)
    }
}
