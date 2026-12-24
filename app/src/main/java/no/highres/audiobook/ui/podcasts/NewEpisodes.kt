package no.highres.audiobook.ui.podcasts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.data.EpisodeWithPodcast
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** How many new episodes the Podcasts tab shows itself; See all has the rest. */
const val NEW_EPISODES_SHOWN = 3

/** The most the New episodes sheet lists. */
private const val NEW_EPISODES_MAX = 100

/** "New episodes" on the Podcasts tab: the newest few of every podcast together. */
@Composable
fun NewEpisodesSection(
    episodes: List<EpisodeWithPodcast>,
    onOpen: (String) -> Unit,
    onPlay: (String) -> Unit,
    onSeeAll: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.new_episodes_title),
                style = Theme.type.titleSm,
                color = Theme.colors.text,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            TextAction(stringResource(R.string.see_all_plain), onSeeAll)
        }
        episodes.take(NEW_EPISODES_SHOWN).forEach { NewEpisodeRow(it, 0.dp, onOpen, onPlay) }
    }
}

/** Every new episode, newest first, and one way to clear them all. Closes itself when none is left. */
@Composable
fun NewEpisodesSheet(onOpen: (String) -> Unit, onPlay: (String) -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val episodes by remember { container.db.podcasts().observeNewEpisodes(NEW_EPISODES_MAX) }
        .collectAsState(initial = null)
    val list = episodes ?: return
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    Sheet(onDismiss, title = stringResource(R.string.new_episodes_title), scrollable = false) {
        TextAction(
            stringResource(R.string.mark_all_seen),
            onClick = { container.podcasts.markAllSeen() },
            modifier = Modifier.padding(start = Space.s3)
        )
        LazyColumn(Modifier.heightIn(max = Panel.listMax)) {
            items(list, key = { it.episode.id }) { NewEpisodeRow(it, Space.s5, onOpen, onPlay) }
        }
        // An episode's own sheet closes back to this one, which would cover its Undo.
        ToastHost(
            container.toasts,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.s2),
            everyToast = true
        )
    }
}

@Composable
private fun NewEpisodeRow(
    row: EpisodeWithPodcast,
    inset: Dp,
    onOpen: (String) -> Unit,
    onPlay: (String) -> Unit
) {
    val c = Theme.colors
    val e = row.episode
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onOpen(e.id) }
            .padding(start = inset, top = Space.s2, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        CoverImage(row.artwork, row.podcastTitle, Modifier.size(CoverSize.mini), corner = Radius.sm)
        Column(Modifier.weight(1f)) {
            Text(e.title, style = Theme.type.bodyStrong, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(dayText(e.publishedAt), row.podcastTitle).filter { it.isNotBlank() }.joinToString(" · "),
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconAction(
            R.drawable.ic_player_play_filled,
            stringResource(R.string.play),
            { onPlay(e.id) },
            size = IconSize.md,
            tint = c.text
        )
    }
}
