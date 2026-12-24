package no.highres.audiobook.ui.podcasts

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.data.PodcastWithNew
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ContinueRow
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.GhostRow
import no.highres.audiobook.ui.components.GhostTile
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LoadingPlaceholder
import no.highres.audiobook.ui.components.rememberGridReorder
import no.highres.audiobook.ui.components.reorderable
import no.highres.audiobook.ui.favourites.FavouritesSheet
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.upnext.UpNextSheet

private const val REFRESH_EVERY_MS = 15 * 60_000L

/** An episode left half heard longer ago than this is not offered under Continue any more. */
private const val CONTINUE_MAX_AGE_MS = 14 * 24 * 60 * 60_000L

/** The Continue row shows whole minutes, so a place saved every few seconds redraws it once a minute. */
private const val CONTINUE_STEP_MS = 60_000L

/**
 * The Podcasts tab: Continue (a half-heard episode the player doesn't hold), the newest episodes of every podcast,
 * Up next, Favourites (once there is one), and followed podcasts in the listener's order with how many new episodes
 * each has. Long-press a podcast to drag it to a new place. The dashed "Add podcast" shows only while there are none.
 */
@Composable
fun PodcastsScreen(toTop: Flow<Any>, onOpenPodcast: (String) -> Unit, onOpenPlayer: () -> Unit) {
    val container = LocalContainer.current
    val podcasts by remember { container.db.podcasts().observeAll() }.collectAsState(initial = null)
    val queued by remember { container.upNext.entries }.collectAsState(initial = emptyList())
    var adding by rememberSaveable { mutableStateOf(false) }
    var upNextOpen by rememberSaveable { mutableStateOf(false) }
    var favouritesOpen by rememberSaveable { mutableStateOf(false) }
    val favourites by remember { container.db.podcasts().observeFavourites() }.collectAsState(initial = emptyList())
    val prefs by container.playbackPrefs.collectAsState()
    val newEpisodes by remember { container.db.podcasts().observeNewEpisodes(NEW_EPISODES_SHOWN) }
        .collectAsState(initial = emptyList())
    val halfHeard by remember {
        container.db.podcasts().observeContinue().map { row ->
            row?.takeIf { System.currentTimeMillis() - (it.episode.lastPlayedAt ?: 0L) < CONTINUE_MAX_AGE_MS }?.let {
                val e = it.episode
                it.copy(
                    episode = e.copy(
                        positionMs = e.positionMs / CONTINUE_STEP_MS * CONTINUE_STEP_MS,
                        pausedAt = null,
                        lastPlayedAt = null
                    )
                )
            }
        }.distinctUntilChanged()
    }.collectAsState(initial = null)
    // Only which item is loaded: the player's state changes twice a second.
    val nowState = container.engine.state.collectAsState()
    val nowId by remember { derivedStateOf { nowState.value?.item?.id } }
    var newOpen by rememberSaveable { mutableStateOf(false) }
    var openEpisode by rememberSaveable { mutableStateOf<String?>(null) }

    /** Plays an episode from here and shows the player, or pauses the one playing. */
    fun play(id: String) {
        container.appScope.launch {
            if (container.engine.loadedId() == id) {
                container.engine.togglePlay()
            } else if (container.engine.load(id, play = true)) {
                newOpen = false
                onOpenPlayer()
            }
        }
    }

    // In the app's scope, so leaving the tab never cuts a refresh short.
    LaunchedEffect(Unit) { container.appScope.launch { container.podcasts.refreshAll(REFRESH_EVERY_MS) } }

    val list = podcasts ?: run {
        LoadingPlaceholder(columns = 3, rows = 2)
        return
    }
    val perRow = prefs.podcastsPerRow
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    // The order shown, moved at once on drop so nothing jumps back while the database catches up.
    var shown by remember(list) { mutableStateOf(list) }
    val grid = rememberLazyGridState()
    LaunchedEffect(toTop) { toTop.collect { grid.animateScrollToItem(0) } }
    val reorder = rememberGridReorder(grid) { ids ->
        shown = ids.mapNotNull { id -> shown.firstOrNull { it.podcast.id == id } }
        container.appScope.launch { container.podcasts.setOrder(ids) }
    }
    val ids = shown.map { it.podcast.id }
    val rows = reorder.order?.let { held -> held.mapNotNull { id -> shown.firstOrNull { it.podcast.id == id } } }
        ?: shown
    LazyVerticalGrid(
        columns = GridCells.Fixed(perRow),
        state = grid,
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
        halfHeard?.takeIf { it.episode.id != nowId }?.let { row ->
            item(key = "continue", span = full) {
                val e = row.episode
                val left = e.durationMs.takeIf { it > 0 }
                    ?.let { stringResource(R.string.time_left, hoursMinutes(it - e.positionMs)) }
                ContinueRow(
                    artwork = row.artwork,
                    title = e.title,
                    detail = listOfNotNull(left, row.podcastTitle).joinToString(" · "),
                    fraction = if (e.durationMs > 0) e.positionMs.toFloat() / e.durationMs else 0f,
                    onOpen = { openEpisode = e.id },
                    onPlay = { play(e.id) }
                )
            }
        }
        if (newEpisodes.isNotEmpty()) {
            item(key = "new", span = full) {
                NewEpisodesSection(
                    newEpisodes,
                    onOpen = { openEpisode = it },
                    onPlay = ::play,
                    onSeeAll = { newOpen = true }
                )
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
        // Shown once there is a favourite, so the tab stays as calm as before until the heart is used.
        if (favourites.isNotEmpty()) {
            item(span = full) {
                ListRow(
                    stringResource(R.string.favourites),
                    subtitle = pluralStringResource(R.plurals.favourites_count, favourites.size, favourites.size),
                    icon = R.drawable.ic_heart,
                    horizontalPadding = 0.dp,
                    onClick = { favouritesOpen = true }
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        null,
                        tint = Theme.colors.textMuted,
                        modifier = Modifier.size(IconSize.sm)
                    )
                }
            }
        }
        // Long-press a podcast and drag it to change the order.
        items(rows, key = { it.podcast.id }) { row ->
            val id = row.podcast.id
            val held = reorder.dragged == id
            val place = Modifier
                .animateItem(placementSpec = if (held) null else tween(Motion.STANDARD))
                .reorderable(reorder, id, ids)
            if (perRow == 1) {
                PodcastRow(row, held, place, onClick = { onOpenPodcast(id) })
            } else {
                PodcastTile(row, place, onClick = { onOpenPodcast(id) })
            }
        }
        if (shown.isEmpty()) {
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
    }

    if (newOpen && openEpisode == null) {
        NewEpisodesSheet(onOpen = { openEpisode = it }, onPlay = ::play, onDismiss = { newOpen = false })
    }

    openEpisode?.let { id ->
        EpisodeSheet(id, onPlay = {
            openEpisode = null
            play(it.id)
        }, onDismiss = { openEpisode = null })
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

    if (favouritesOpen) {
        FavouritesSheet(
            onPlaying = {
                favouritesOpen = false
                onOpenPlayer()
            },
            onDismiss = { favouritesOpen = false }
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
private fun PodcastRow(row: PodcastWithNew, held: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Theme.colors
    val p = row.podcast
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = CoverSize.list + Space.s5)
            .clip(RoundedCornerShape(Radius.md))
            // A held row gets a surface, so it reads as lifted above the rows it passes.
            .background(if (held) c.surfaceOverlay else Color.Transparent)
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
private fun PodcastTile(row: PodcastWithNew, modifier: Modifier, onClick: () -> Unit) {
    val c = Theme.colors
    val p = row.podcast
    Column(
        modifier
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
