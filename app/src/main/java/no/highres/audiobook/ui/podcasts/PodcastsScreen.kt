package no.highres.audiobook.ui.podcasts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.PodcastWithNew
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.GhostCover
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LoadingPlaceholder
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.upnext.UpNextSheet

private const val REFRESH_EVERY_MS = 15 * 60_000L
private val ROW_COVER = 64.dp

/** The Podcasts tab: followed podcasts with how many new episodes each has, and a dashed "Add podcast" row. */
@Composable
fun PodcastsScreen(onOpenPodcast: (String) -> Unit, onOpenPlayer: () -> Unit) {
    val container = LocalContainer.current
    val podcasts by remember { container.db.podcasts().observeAll() }.collectAsState(initial = null)
    val queued by remember { container.upNext.entries }.collectAsState(initial = emptyList())
    var adding by rememberSaveable { mutableStateOf(false) }
    var upNextOpen by rememberSaveable { mutableStateOf(false) }

    // In the app's scope, so leaving the tab never cuts a refresh short.
    LaunchedEffect(Unit) { container.appScope.launch { container.podcasts.refreshAll(REFRESH_EVERY_MS) } }

    val list = podcasts ?: run {
        LoadingPlaceholder(columns = 3, rows = 2)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.s8)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s3, top = Space.s6, bottom = Space.s2),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.tab_podcasts),
                    style = Theme.type.largeTitle,
                    color = Theme.colors.text,
                    modifier = Modifier.weight(1f)
                )
                IconAction(R.drawable.ic_plus, stringResource(R.string.add_podcast), { adding = true })
            }
        }
        item {
            ListRow(
                stringResource(R.string.up_next),
                subtitle = if (queued.isEmpty()) {
                    stringResource(R.string.nothing_queued)
                } else {
                    pluralStringResource(R.plurals.up_next_count, queued.size, queued.size)
                },
                icon = R.drawable.ic_playlist,
                onClick = { upNextOpen = true }
            ) {
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    null,
                    tint = Theme.colors.textMuted,
                    modifier = Modifier.size(IconSize.sm)
                )
            }
        }
        items(list, key = { it.podcast.id }) { row ->
            PodcastRow(row, onClick = { onOpenPodcast(row.podcast.id) })
        }
        item { AddPodcastRow(onClick = { adding = true }) }
    }

    if (upNextOpen) {
        UpNextSheet(
            onPlaying = {
                upNextOpen = false
                onOpenPlayer()
            },
            onDismiss = { upNextOpen = false }
        )
    }

    if (adding) {
        AddPodcastSheet(
            onDismiss = { adding = false },
            onFollowedFromLink = { id ->
                adding = false
                onOpenPodcast(id)
            }
        )
    }
}

@Composable
private fun PodcastRow(row: PodcastWithNew, onClick: () -> Unit) {
    val c = Theme.colors
    val p = row.podcast
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_COVER + Space.s5)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s5, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        CoverImage(p.artwork, p.shownTitle, Modifier.size(ROW_COVER))
        Column(Modifier.weight(1f)) {
            Text(
                p.shownTitle,
                style = Theme.type.bodyStrong,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (p.author.isNotBlank()) {
                Text(
                    p.author,
                    style = Theme.type.caption,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (row.newCount > 0) {
            Text(
                pluralStringResource(R.plurals.new_episodes, row.newCount, row.newCount),
                style = Theme.type.caption,
                color = c.accent
            )
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            null,
            tint = c.textMuted,
            modifier = Modifier.size(IconSize.sm)
        )
    }
}

@Composable
private fun AddPodcastRow(onClick: () -> Unit) {
    val c = Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.s3)
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s2, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        GhostCover(Modifier.size(ROW_COVER))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.add_podcast), style = Theme.type.bodyStrong, color = c.textMuted)
            Text(stringResource(R.string.add_podcast_hint), style = Theme.type.caption, color = c.textMuted)
        }
    }
}
