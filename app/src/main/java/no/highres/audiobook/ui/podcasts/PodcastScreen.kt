package no.highres.audiobook.ui.podcasts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.podcast.IntroOutro
import no.highres.audiobook.ui.LIVE_STEP_MS
import no.highres.audiobook.ui.LiveItem
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.NotFound
import no.highres.audiobook.ui.components.SearchField
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.format.EpisodeDay
import no.highres.audiobook.ui.format.episodeDay
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.speedLabel
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.library.LibrarySearch
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Mark
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

private enum class PodcastSheet { SETTINGS, EDIT, UNSUBSCRIBE }

/** One podcast: cover, name, settings and edit, and its episodes in the podcast's own order (newest first by default). */
@Composable
fun PodcastScreen(podcastId: String, onBack: () -> Unit, onOpenPlayer: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    // Null while loading; PodcastLookup(null) once the podcast is gone (for example just unfollowed).
    val lookup by remember(podcastId) { container.db.podcasts().observe(podcastId).map { PodcastLookup(it) } }
        .collectAsState(initial = null)
    // Null until the database answers, so "No episodes" never flashes while the page opens.
    // While an episode plays its place is saved every few seconds, which re-reads this whole list. Rows show
    // whole minutes (the loaded episode follows the player instead), so a save that changes nothing they show
    // is dropped here and the list doesn't redraw.
    val loadedEpisodes by remember(podcastId) {
        container.db.podcasts().observeEpisodes(podcastId)
            .map { list ->
                list.map {
                    it.copy(
                        positionMs = it.positionMs / ROW_STEP_MS * ROW_STEP_MS,
                        pausedAt = null,
                        lastPlayedAt = null
                    )
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }.collectAsState(initial = null)
    val oldestFirst = lookup?.podcast?.oldestFirst == true
    var searching by rememberSaveable(podcastId) { mutableStateOf(false) }
    var query by rememberSaveable(podcastId) { mutableStateOf("") }
    // Back closes the search first.
    BackHandler(enabled = searching) {
        searching = false
        query = ""
    }
    val searchActive = searching && query.isNotBlank()
    // The All / Favourites filter only shows once this podcast has a favourite, and turns itself off with the last.
    var favouritesOnly by rememberSaveable(podcastId) { mutableStateOf(false) }
    val hasFavourites = loadedEpisodes.orEmpty().any { it.isFavourite }
    // Search looks through every episode, as the filter is hidden while searching.
    val showFavourites = favouritesOnly && hasFavourites && !searching
    val episodes = loadedEpisodes.orEmpty()
        .let { if (oldestFirst) it.asReversed() else it }
        .let { list -> if (showFavourites) list.filter { it.isFavourite } else list }
        .let { list -> if (searchActive) list.filter { LibrarySearch.matches(query, it.title) } else list }
    // Only which episode is loaded, whether it plays and a coarse position: the engine ticks twice a second,
    // and reading its full state here would redraw the whole list each time.
    val nowState = container.engine.state.collectAsState()
    val live by remember {
        derivedStateOf {
            nowState.value?.let { LiveItem(it.item.id, it.isPlaying, it.positionMs / LIVE_STEP_MS * LIVE_STEP_MS) }
        }
    }
    val queued by remember { container.upNext.ids }.collectAsState(initial = emptyList())
    var sheet by rememberSaveable { mutableStateOf<PodcastSheet?>(null) }
    var openEpisode by rememberSaveable { mutableStateOf<String?>(null) }
    val c = Theme.colors

    var refreshFailed by remember(podcastId) { mutableStateOf(false) }
    // Only true while a fetch really runs, so "Checking for new episodes" never flashes when the feed was
    // checked a moment ago.
    var refreshing by remember(podcastId) { mutableStateOf(false) }
    LaunchedEffect(podcastId) {
        // Checked a moment ago (opening the page again, or a screen turn): no need to fetch the whole feed again.
        val last = container.db.podcasts().get(podcastId)?.lastRefreshedAt ?: 0L
        if (System.currentTimeMillis() - last >= PAGE_REFRESH_MIN_MS) {
            refreshing = true
            refreshFailed = !container.podcasts.refresh(podcastId)
            refreshing = false
        }
    }
    val found = lookup ?: return
    // The list waits for its episodes, so a scroll position kept from an earlier visit lands on the same row.
    if (loadedEpisodes == null) return
    val p = found.podcast
    if (p == null) {
        NotFound(stringResource(R.string.podcast_not_found), onBack)
        return
    }
    fun play(e: Episode) {
        scope.launch {
            if (container.engine.state.value?.item?.id == e.id) {
                container.engine.togglePlay()
            } else if (container.engine.load(e.id, play = true)) {
                onOpenPlayer()
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
                Spacer(Modifier.weight(1f))
                IconAction(R.drawable.ic_settings, stringResource(R.string.podcast_settings), {
                    sheet = PodcastSheet.SETTINGS
                })
            }
        }
        item { Header(p) }
        item {
            EpisodesHeader(
                searching,
                query,
                onQueryChange = { query = it },
                onSearch = { searching = true },
                // New ones keep their dot until they are played or looked at, so the page never forgets them by itself.
                onMarkSeen = if (loadedEpisodes.orEmpty().any { it.isNew }) {
                    { container.podcasts.markSeen(podcastId) }
                } else {
                    null
                },
                onCancel = {
                    searching = false
                    query = ""
                }
            )
        }
        if (hasFavourites && !searching) {
            item {
                Segmented(
                    listOf(stringResource(R.string.all_episodes), stringResource(R.string.favourites)),
                    selected = if (showFavourites) 1 else 0,
                    onSelect = { favouritesOnly = it == 1 },
                    modifier = Modifier.padding(start = Space.s5, end = Space.s5, bottom = Space.s2)
                )
            }
        }
        if (searchActive && episodes.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.search_episodes_empty, query.trim()),
                    style = Theme.type.body,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
                )
            }
        }
        // A quiet note while the feed is checked, so the listener knows new episodes may still appear.
        if (refreshing) {
            item {
                Text(
                    stringResource(R.string.checking_episodes),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s1)
                )
            }
        }
        if (refreshFailed) {
            item {
                Text(
                    stringResource(if (episodes.isEmpty()) R.string.refresh_failed_empty else R.string.refresh_failed),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s1)
                )
            }
        }
        // An empty list only says "No episodes" once the feed has been checked.
        if (loadedEpisodes?.isEmpty() == true && !refreshing && !refreshFailed) {
            item {
                Text(
                    stringResource(R.string.no_episodes),
                    style = Theme.type.body,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
                )
            }
        }
        items(episodes, key = { it.id }) { e ->
            val l = live?.takeIf { it.id == e.id }
            EpisodeRow(
                e,
                playing = l?.playing == true,
                positionMs = l?.positionMs ?: e.positionMs,
                speed = p.speed,
                queued = e.id in queued,
                onOpen = { openEpisode = e.id },
                onPlay = { play(e) },
                onUpNext = { container.appScope.launch { container.upNext.toggle(e.id) } }
            )
        }
        item { Spacer(Modifier.padding(bottom = Space.s8)) }
    }

    when (sheet) {
        PodcastSheet.SETTINGS -> PodcastSettingsSheet(
            p,
            onEdit = { sheet = PodcastSheet.EDIT },
            onUnsubscribe = { sheet = PodcastSheet.UNSUBSCRIBE },
            onDismiss = { sheet = null }
        )

        PodcastSheet.EDIT -> EditPodcastSheet(p, onDismiss = { sheet = null })

        PodcastSheet.UNSUBSCRIBE -> UnsubscribeSheet(p, onDone = onBack, onDismiss = { sheet = null })

        null -> Unit
    }
    openEpisode?.let { id ->
        EpisodeSheet(id, onPlay = { e ->
            openEpisode = null
            play(e)
        }, onDismiss = { openEpisode = null })
    }
}

/** The podcast's cover beside its name, so the episodes start near the top of the screen. */
@Composable
private fun Header(p: Podcast) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        CoverImage(p.artwork, p.shownTitle, Modifier.size(CoverSize.podcast), corner = Radius.lg)
        Column(Modifier.weight(1f)) {
            Text(
                p.shownTitle,
                style = Theme.type.titleMd,
                color = c.text,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                publisherText(p),
                style = Theme.type.body,
                color = c.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // Only what differs from a plain podcast: normal speed and no skips say nothing.
            val chosen = listOfNotNull(
                p.speed.takeIf { abs(it - 1f) > SPEED_EPSILON }?.let { speedLabel(it) },
                p.introSkipSec.takeIf { it > 0 }?.let { stringResource(R.string.skips_intro, it) },
                p.outroSkipSec.takeIf { it > 0 }?.let { stringResource(R.string.skips_outro, it) }
            )
            if (chosen.isNotEmpty()) {
                Text(
                    chosen.joinToString(" · "),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = Space.s1)
                )
            }
        }
    }
}

/** "Episodes" with "Mark all as seen" while something is new, and a search button; while searching, the search field takes its place. */
@Composable
private fun EpisodesHeader(
    searching: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onMarkSeen: (() -> Unit)?,
    onCancel: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s3, top = Space.s6, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (searching) {
            SearchField(
                query,
                onQueryChange,
                hint = stringResource(R.string.search_episodes_hint),
                modifier = Modifier.weight(1f),
                autoFocus = true
            )
            TextAction(stringResource(R.string.cancel), onClick = onCancel)
        } else {
            Text(
                stringResource(R.string.episodes),
                style = Theme.type.titleSm,
                color = Theme.colors.text,
                modifier = Modifier.weight(1f)
            )
            if (onMarkSeen != null) TextAction(stringResource(R.string.mark_all_seen), onMarkSeen)
            IconAction(R.drawable.ic_search, stringResource(R.string.search_episodes), onSearch)
        }
    }
}

/** Date, title, what is left and the download; Up next and play, both without a frame, on the right. */
@Composable
private fun EpisodeRow(
    e: Episode,
    playing: Boolean,
    positionMs: Long,
    speed: Float,
    queued: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onUpNext: () -> Unit
) {
    val c = Theme.colors
    val played = e.played || IntroOutro.isPlayed(positionMs, e.durationMs)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = Space.s5, end = Space.s3, top = Space.s3, bottom = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s1)
            ) {
                if (e.isNew) Box(Modifier.size(Mark.dot).clip(CircleShape).background(c.accent))
                Text(dayText(e.publishedAt), style = Theme.type.caption, color = c.textMuted)
                // A small quiet heart: the row stays calm, the sheet holds the button.
                if (e.isFavourite) {
                    Icon(
                        painterResource(R.drawable.ic_heart_filled),
                        stringResource(R.string.favourite),
                        tint = c.textMuted,
                        modifier = Modifier.size(IconSize.xs)
                    )
                }
            }
            Text(
                e.title,
                style = Theme.type.bodyStrong,
                // Played episodes step back with a quieter colour (not transparency, which drops contrast).
                color = if (played && !playing) c.textMuted else c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val status = when {
                played -> stringResource(R.string.episode_played)

                positionMs > 0 && e.durationMs > 0 ->
                    stringResource(R.string.time_left, hoursMinutes(timeLeftMs(e.durationMs - positionMs, speed)))

                e.durationMs > 0 -> hoursMinutes(e.durationMs)

                else -> ""
            }
            Text(
                listOf(status, downloadStatus(e)).filter { it.isNotEmpty() }.joinToString(" · "),
                style = Theme.type.caption,
                color = if (playing) c.accent else c.textMuted
            )
        }
        // The two that are used from the list; the rest is one tap away in the episode's sheet.
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(
                if (queued) R.drawable.ic_playlist else R.drawable.ic_playlist_add,
                stringResource(if (queued) R.string.remove_from_up_next else R.string.add_to_up_next),
                onUpNext,
                size = IconSize.md,
                tint = if (queued) c.accent else c.textMuted
            )
            IconAction(
                if (playing) R.drawable.ic_player_pause_filled else R.drawable.ic_player_play_filled,
                stringResource(if (playing) R.string.pause else R.string.play),
                onPlay,
                size = IconSize.md,
                tint = if (playing) c.accent else c.text
            )
        }
    }
}

/** Nothing while streamed; how far the download has come, or that the episode is on the phone. */
@Composable
private fun downloadStatus(e: Episode): String = when (e.download) {
    DownloadState.NONE -> ""

    DownloadState.DONE -> stringResource(R.string.downloaded)

    DownloadState.QUEUED, DownloadState.DOWNLOADING -> {
        val container = LocalContainer.current
        val progress by remember(e.id) { container.podcasts.downloadProgress(e.id) }.collectAsState(initial = null)
        progress?.let { stringResource(R.string.downloading_pct, (it * 100).toInt()) }
            ?: stringResource(R.string.waiting_to_download)
    }
}

@Composable
internal fun dayText(ms: Long): String = when (val d = episodeDay(ms, System.currentTimeMillis())) {
    EpisodeDay.Today -> stringResource(R.string.today)
    EpisodeDay.Yesterday -> stringResource(R.string.yesterday)
    is EpisodeDay.On -> d.text
    EpisodeDay.Unknown -> ""
}

/** A podcast page fetches its feed when opened, but not again within this long. */
private const val PAGE_REFRESH_MIN_MS = 5 * 60_000L

/** Wraps the observed row so "still loading" (null) and "gone" (podcast == null) differ. */
private class PodcastLookup(val podcast: Podcast?)

/** Speeds closer than this are the same speed. */
private const val SPEED_EPSILON = 0.01f

/** Rows show time left in minutes, so their saved places only need to change a minute at a time. */
private const val ROW_STEP_MS = 60_000L
