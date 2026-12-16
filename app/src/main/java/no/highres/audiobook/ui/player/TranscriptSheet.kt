package no.highres.audiobook.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import no.highres.audiobook.R
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.podcast.Transcript
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** What the transcript sheet shows while and after it loads. */
private sealed interface TranscriptState {
    data object Loading : TranscriptState

    data object Failed : TranscriptState

    data class Ready(val lines: List<Transcript.Line>) : TranscriptState
}

/**
 * The episode's transcript from its feed. Timed transcripts follow the audio: the line playing now is shown in full
 * colour and kept in view, and tapping a line jumps there. Untimed ones (HTML, plain text) are only shown.
 */
@Composable
fun TranscriptSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val episode by remember(now.item.id) { container.db.podcasts().observeEpisode(now.item.id) }
        .collectAsState(initial = null)
    var state by remember(now.item.id) { mutableStateOf<TranscriptState>(TranscriptState.Loading) }
    val e = episode
    LaunchedEffect(e?.id, e?.transcriptUrl) {
        val url = e?.transcriptUrl ?: return@LaunchedEffect
        val lines = runCatching { container.podcasts.extras.transcript(e.podcastId, e.id, url, e.transcriptType) }
            .getOrNull()
        state = if (lines == null) TranscriptState.Failed else TranscriptState.Ready(lines)
    }
    Sheet(onDismiss, title = stringResource(R.string.transcript), scrollable = false) {
        when (val s = state) {
            TranscriptState.Loading -> Note(stringResource(R.string.transcript_loading))

            TranscriptState.Failed -> Note(stringResource(R.string.transcript_failed))

            is TranscriptState.Ready -> if (s.lines.isEmpty()) {
                Note(stringResource(R.string.transcript_empty))
            } else {
                Lines(s.lines, now)
            }
        }
    }
}

@Composable
private fun Lines(lines: List<Transcript.Line>, now: NowPlaying) {
    val c = Theme.colors
    val engine = LocalContainer.current.engine
    val timed = lines.any { it.startMs != null }
    val current = if (timed) Transcript.lineAt(lines, now.positionMs) else -1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    // The line playing now stays in view, unless the listener is scrolling through the text themselves.
    LaunchedEffect(current) {
        if (current >= 0 && !listState.isScrollInProgress) listState.animateScrollToItem((current - 1).coerceAtLeast(0))
    }
    if (!timed) Note(stringResource(R.string.transcript_read_only))
    LazyColumn(state = listState, modifier = Modifier.heightIn(max = Panel.listMax)) {
        itemsIndexed(lines) { i, line ->
            val start = line.startMs
            val speakerChanged = line.speaker != null && line.speaker != lines.getOrNull(i - 1)?.speaker
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (start != null) {
                            Modifier.clickable(role = Role.Button) { engine.seekTo(start) }
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = Space.s5, vertical = Space.s2)
            ) {
                if (speakerChanged) {
                    Text(line.speaker.orEmpty(), style = Theme.type.caption, color = c.textMuted)
                }
                Text(
                    line.text,
                    style = Theme.type.body,
                    color = if (!timed || i == current) c.text else c.textMuted
                )
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = Theme.type.caption,
        color = Theme.colors.textMuted,
        modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
    )
}
