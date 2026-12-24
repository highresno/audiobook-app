package no.highres.audiobook.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.net.online
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ContinueRow
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.GhostRow
import no.highres.audiobook.ui.components.GhostTile
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.LoadingPlaceholder
import no.highres.audiobook.ui.components.PlayButton
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.ProgressLine
import no.highres.audiobook.ui.components.SearchField
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.drive.WelcomeScreen
import no.highres.audiobook.ui.drive.rememberDriveConnector
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

enum class LibraryFilter(val label: Int) {
    UNFINISHED(R.string.filter_unfinished),
    IN_PROGRESS(R.string.filter_in_progress),
    NOT_STARTED(R.string.filter_not_started),
    FINISHED(R.string.filter_finished),
    AUTHORS(R.string.filter_authors),
    SERIES(R.string.filter_series)
}

@Composable
fun LibraryScreen(
    toTop: Flow<Any>,
    onImport: () -> Unit,
    onOpenBook: (String) -> Unit,
    onPlay: (String) -> Unit
) {
    val container = LocalContainer.current
    val books by remember { container.db.books().observeAll() }.collectAsState(initial = null)
    // The order shown, kept while the screen is open (see StableOrder).
    var order by remember { mutableStateOf<List<String>>(emptyList()) }
    // The position ticks twice a second while playing. Only the Continue card reads it, so the grid stays still.
    val nowState = container.engine.state.collectAsState()
    val nowId by remember { derivedStateOf { nowState.value?.item?.id } }
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.UNFINISHED) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var author by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // Back from one author's books goes to the author list, not out of the app.
    BackHandler(enabled = author != null) { author = null }
    // Back closes the search first.
    BackHandler(enabled = searching) {
        searching = false
        query = ""
    }

    val drive by container.settings.drive.collectAsState(initial = null)
    val prefs by container.playbackPrefs.collectAsState()
    val perRow = prefs.booksPerRow
    val asRows = perRow == 1
    val context = LocalContext.current
    val online by remember { context.online() }.collectAsState(initial = true)
    val loaded = books
    val driveState = drive
    if (loaded == null || driveState == null) {
        LoadingPlaceholder()
        return
    }
    val all = StableOrder.keep(order, loaded) { it.id }
    SideEffect { order = all.map { it.id } }
    if (all.isEmpty() && !driveState.connected && !driveState.skipped) {
        WelcomeScreen()
        return
    }
    if (all.isEmpty()) {
        EmptyLibrary(onImport)
        return
    }
    // The mini player already holds the book that is loaded, so the card is only for another one.
    val continueBook = all.firstOrNull { it.status == BookStatus.IN_PROGRESS && it.storage.hasAudio }
        ?.takeIf { it.id != nowId }
    val grid = rememberLazyGridState()
    LaunchedEffect(toTop) { toTop.collect { grid.animateScrollToItem(0) } }

    val searchActive = searching && query.isNotBlank()
    val shown: List<Book> = if (searching) {
        all.filter { LibrarySearch.matches(query, it.title, it.author, it.series) }
    } else {
        filteredBooks(all, filter, author)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(perRow),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Space.s5,
            end = Space.s5,
            bottom = Space.s8
        ),
        horizontalArrangement = Arrangement.spacedBy(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s5)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Header(onImport, onSearch = { searching = true })
        }
        if (searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SearchField(
                        query,
                        { query = it },
                        hint = stringResource(R.string.search_library_hint),
                        modifier = Modifier.weight(1f),
                        autoFocus = true
                    )
                    TextAction(stringResource(R.string.cancel), onClick = {
                        searching = false
                        query = ""
                    })
                }
            }
        }
        if (driveState.needsReconnect) {
            item(span = { GridItemSpan(maxLineSpan) }) { ReconnectNote() }
        } else if (driveState.connected && !online) {
            item(span = { GridItemSpan(maxLineSpan) }) { OfflineNote() }
        }
        if (continueBook != null && !searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ContinueCard(continueBook, onOpen = { onOpenBook(continueBook.id) }, onPlay = {
                    onPlay(continueBook.id)
                })
            }
        }
        val seriesGroups = SeriesGroups.of(shown, { it.series }, { it.seriesIndex }, { it.title })
        // Keyed by the real (trimmed) author so a book with no author can be opened too; "de Waal" sorts with D.
        val authors = all.groupBy { it.author.trim() }.toList().sortedBy { it.first.lowercase() }
        if (!searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FilterRow(
                    filter,
                    author,
                    count = when {
                        filter == LibraryFilter.AUTHORS && author == null -> authors.size
                        filter == LibraryFilter.SERIES -> seriesGroups.size
                        else -> shown.size
                    },
                    onClick = { showFilter = true }
                )
            }
        }
        if (!searching && filter == LibraryFilter.AUTHORS && author == null) {
            authors.forEach { (name, list) ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ListRow(
                        title = name.ifEmpty { stringResource(R.string.unknown_author) },
                        subtitle = pluralStringResource(R.plurals.books_count, list.size, list.size),
                        horizontalPadding = 0.dp,
                        onClick = { author = name }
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
        } else if (!searching && filter == LibraryFilter.SERIES) {
            if (seriesGroups.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.series_empty),
                        style = Theme.type.body,
                        color = Theme.colors.textMuted,
                        modifier = Modifier.padding(vertical = Space.s8),
                        textAlign = TextAlign.Center
                    )
                }
            }
            seriesGroups.forEach { group ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "series:" + group.series) {
                    SeriesHeader(group.series, group.books.size)
                }
                items(group.books, key = { it.id }) { b ->
                    BookTile(
                        b,
                        active = nowId == b.id,
                        seriesNumber = b.seriesIndex?.let(::formatIndex),
                        asRow = asRows,
                        onClick = { onOpenBook(b.id) }
                    )
                }
            }
        } else {
            items(shown, key = { it.id }) { b ->
                BookTile(b, active = nowId == b.id, asRow = asRows, onClick = { onOpenBook(b.id) })
            }
            // Only when nothing is left to listen to: otherwise + at the top is the one way to import.
            if (!searching && filter == LibraryFilter.UNFINISHED && shown.isEmpty()) {
                item {
                    val title = stringResource(R.string.import_audiobook)
                    val hint = stringResource(R.string.import_hint)
                    if (asRows) GhostRow(title, hint, onImport) else GhostTile(title, hint, onImport)
                }
            }
            if (shown.isEmpty() && (searchActive || (!searching && filter != LibraryFilter.UNFINISHED))) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (searchActive) {
                            stringResource(R.string.search_library_empty, query.trim())
                        } else {
                            stringResource(R.string.library_filter_empty)
                        },
                        style = Theme.type.body,
                        color = Theme.colors.textMuted,
                        modifier = Modifier.padding(vertical = Space.s8),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    if (showFilter) {
        Sheet(onDismiss = { showFilter = false }, title = stringResource(R.string.filter_title)) {
            LibraryFilter.entries.forEach { f ->
                ListRow(
                    title = stringResource(f.label),
                    highlighted = f == filter,
                    onClick = {
                        filter = f
                        author = null
                        showFilter = false
                    }
                ) {
                    if (f == filter) {
                        Icon(painterResource(R.drawable.ic_check), null, tint = Theme.colors.accent)
                    }
                }
            }
        }
    }
}

/** The books a filter shows. Authors shows one author's books once one is picked. */
private fun filteredBooks(all: List<Book>, filter: LibraryFilter, author: String?): List<Book> = when (filter) {
    // About what's next: finished books live under Finished (and in search).
    LibraryFilter.UNFINISHED -> all.filter { it.status != BookStatus.FINISHED }

    LibraryFilter.IN_PROGRESS -> all.filter { it.status == BookStatus.IN_PROGRESS }

    LibraryFilter.NOT_STARTED -> all.filter { it.status == BookStatus.NOT_STARTED }

    LibraryFilter.FINISHED -> all.filter { it.status == BookStatus.FINISHED }

    LibraryFilter.AUTHORS -> author?.let { a -> all.filter { it.author.trim() == a } } ?: emptyList()

    LibraryFilter.SERIES -> all.filter { it.series != null }
        .sortedWith(compareBy<Book> { it.series }.thenBy { it.seriesIndex ?: Double.MAX_VALUE })
}

@Composable
private fun Header(onImport: () -> Unit, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s6, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.tab_library),
            style = Theme.type.largeTitle,
            color = Theme.colors.text,
            modifier = Modifier.weight(1f)
        )
        IconAction(R.drawable.ic_search, stringResource(R.string.search_library), onSearch)
        IconAction(R.drawable.ic_plus, stringResource(R.string.import_audiobook), onImport)
    }
}

/** The last book that was listened to, when the player holds something else. */
@Composable
private fun ContinueCard(book: Book, onOpen: () -> Unit, onPlay: () -> Unit) {
    val left = hoursMinutes(timeLeftMs(book.durationMs - book.positionMs, book.speed))
    ContinueRow(
        artwork = book.coverPath,
        title = book.title,
        // What is left comes first: the end of a long line is what gets cut.
        detail = listOf(stringResource(R.string.time_left, left), book.author).filter { it.isNotBlank() }
            .joinToString(" · "),
        fraction = if (book.durationMs > 0) book.positionMs.toFloat() / book.durationMs else 0f,
        onOpen = onOpen,
        onPlay = onPlay
    )
}

@Composable
private fun FilterRow(filter: LibraryFilter, author: String?, count: Int, onClick: () -> Unit) {
    val c = Theme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .heightIn(min = TouchTarget)
                .clip(RoundedCornerShape(Radius.sm))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = Space.s1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s1)
        ) {
            Text(
                author?.ifEmpty {
                    stringResource(R.string.unknown_author)
                } ?: stringResource(filter.label),
                style = Theme.type.bodyStrong,
                color = c.text
            )
            Icon(
                painterResource(R.drawable.ic_chevron_down),
                null,
                tint = c.textMuted,
                modifier = Modifier.size(IconSize.sm)
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            pluralStringResource(
                when {
                    filter == LibraryFilter.AUTHORS && author == null -> R.plurals.authors_count
                    filter == LibraryFilter.SERIES -> R.plurals.series_count
                    else -> R.plurals.books_count
                },
                count,
                count
            ),
            style = Theme.type.caption,
            color = c.textMuted
        )
    }
}

@Composable
private fun SeriesHeader(name: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s2),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        Text(
            name,
            style = Theme.type.titleSm,
            color = Theme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() }
        )
        Text(
            pluralStringResource(R.plurals.books_count, count, count),
            style = Theme.type.label,
            color = Theme.colors.textMuted
        )
    }
}

@Composable
private fun ReconnectNote() {
    val c = Theme.colors
    val connector = rememberDriveConnector()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface)
            .clickable(role = Role.Button, onClick = connector.connect)
            .padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        Icon(painterResource(R.drawable.ic_cloud_off), null, tint = c.warning, modifier = Modifier.size(IconSize.md))
        Text(
            stringResource(R.string.drive_needs_reconnect),
            style = Theme.type.small,
            color = c.text,
            modifier = Modifier.weight(1f)
        )
        Text(stringResource(R.string.reconnect), style = Theme.type.bodyStrong, color = c.accent)
    }
}

/** Google Drive can't be reached: a calm note, as in the prototype. Uploads wait and start by themselves. */
@Composable
private fun OfflineNote() {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        Icon(painterResource(R.drawable.ic_cloud_off), null, tint = c.warning, modifier = Modifier.size(IconSize.sm))
        Text(stringResource(R.string.drive_offline_note), style = Theme.type.small, color = c.textMuted)
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    val c = Theme.colors
    Column(Modifier.fillMaxSize().padding(horizontal = Space.s5)) {
        Text(
            stringResource(R.string.tab_library),
            style = Theme.type.largeTitle,
            color = c.text,
            modifier = Modifier.padding(top = Space.s6 + Space.s2)
        )
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(stringResource(R.string.library_empty_title), style = Theme.type.titleSm, color = c.text)
            Text(
                stringResource(R.string.library_empty_body),
                style = Theme.type.body,
                color = c.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp).padding(top = Space.s2, bottom = Space.s5)
            )
            PrimaryButton(stringResource(R.string.import_audiobook), onImport, Modifier.widthIn(min = 240.dp))
            Text(
                stringResource(R.string.import_hint),
                style = Theme.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(top = Space.s3)
            )
        }
    }
}

fun formatIndex(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
