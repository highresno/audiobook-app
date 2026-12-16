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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.data.PodcastWithNew
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.GhostRow
import no.highres.audiobook.ui.components.GhostTile
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LoadingPlaceholder
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.upnext.UpNextSheet

private const val REFRESH_EVERY_MS = 15 * 60_000L

/** The Podcasts tab: followed podcasts with how many new episodes each has, and a dashed "Add podcast" row. */
@Composable
fun PodcastsScreen(onOpenPodcast: (String) -> Unit, onOpenPlayer: () -> Unit) {
    val container = LocalContainer.current
    val podcasts by remember { container.db.podcasts().observeAll() }.collectAsState(initial = null)
    val queued by remember { container.upNext.entries }.collectAsState(initial = emptyList())
    var adding by rememberSaveable { mutableStateOf(false) }
    var upNextOpen by rememberSaveable { mutableStateOf(false) }
    val prefs by container.playbackPrefs.collectAsState()

    // In the app's scope, so leaving the tab never cuts a refresh short.
    LaunchedEffect(Unit) { container.appScope.launch { container.podcasts.refreshAll(REFRESH_EVERY_MS) } }

    val list = podcasts ?: run {
        LoadingPlaceholder(columns = 3, rows = 2)
        return
    }
    val perRow = prefs.podcastsPerRow
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(perRow),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.s5, end = Space.s5, bottom = Space.s8),
        horizontalArrangement = Arrangement.spacedBy(Space.s4),
        verticalArrangement = Arrangement.spacedBy(if (perRow == 1) 0.dp else Space.s5)
    ) {
        item(span = full) {
            Row(
                Modifier.fillMaxWidth().padding(top = Space.s6, bottom = Space.s2),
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
        item(span = full) {
            ListRow(
                stringResource(R.string.up_next),
                subtitle = if (queued.isEmpty()) {
                    stringResource(R.string.nothing_queued)
                } else {
                    pluralStringResource(R.plurals.up_next_count, queued.size, queued.size)
                },
                icon = R.drawable.ic_playlist,
                horizontalPadding = 0.dp,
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
            if (perRow == 1) {
                PodcastRow(row, onClick = { onOpenPodcast(row.podcast.id) })
            } else {
                PodcastTile(row, onClick = { onOpenPodcast(row.podcast.id) })
            }
        }
        item {
            val title = stringResource(R.string.add_podcast)
            val hint = stringResource(R.string.add_podcast_hint)
            if (perRow == 1) {
                GhostRow(title, hint, { adding = true })
            } else {
                GhostTile(title, hint, { adding = true })
            }
        }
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
            .heightIn(min = CoverSize.list + Space.s5)
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        CoverImage(p.artwork, p.shownTitle, Modifier.size(CoverSize.list))
        Column(Modifier.weight(1f)) {
            Text(
                p.shownTitle,
                style = Theme.type.bodyStrong,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                publisherText(p),
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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

/** A podcast as a cover with its name below, when Podcasts shows two or more per row. */
@Composable
private fun PodcastTile(row: PodcastWithNew, onClick: () -> Unit) {
    val c = Theme.colors
    val p = row.podcast
    Column(
        Modifier
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        CoverImage(p.artwork, p.shownTitle, Modifier.fillMaxWidth())
        Text(
            p.shownTitle,
            style = Theme.type.bodyStrong,
            color = c.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (row.newCount > 0) {
            Text(
                pluralStringResource(R.plurals.new_episodes, row.newCount, row.newCount),
                style = Theme.type.caption,
                color = c.accent,
                maxLines = 1
            )
        } else {
            Text(
                publisherText(p),
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The publisher, or "Unknown publisher" when neither the listener nor the feed named one. */
@Composable
internal fun publisherText(p: Podcast): String =
    p.shownAuthor.ifBlank { stringResource(R.string.unknown_publisher) }
