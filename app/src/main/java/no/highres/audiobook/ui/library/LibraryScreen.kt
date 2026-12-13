package no.highres.audiobook.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.drive.TransferState
import no.highres.audiobook.net.online
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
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
    ALL(R.string.filter_all),
    IN_PROGRESS(R.string.filter_in_progress),
    NOT_STARTED(R.string.filter_not_started),
    FINISHED(R.string.filter_finished),
    AUTHORS(R.string.filter_authors),
    SERIES(R.string.filter_series)
}

@Composable
fun LibraryScreen(onImport: () -> Unit, onOpenBook: (String) -> Unit, onPlay: (String) -> Unit) {
    val container = LocalContainer.current
    val books by remember { container.db.books().observeAll() }.collectAsState(initial = null)
    // The order shown, kept while the screen is open (see StableOrder).
    var order by remember { mutableStateOf<List<String>>(emptyList()) }
    // The position ticks twice a second while playing. Only the Continue card reads it, so the grid stays still.
    val nowState = container.engine.state.collectAsState()
    val nowId by remember { derivedStateOf { nowState.value?.item?.id } }
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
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
    val continueBook = all.firstOrNull { it.id == nowId && it.status != BookStatus.FINISHED }
        ?: all.firstOrNull { it.status == BookStatus.IN_PROGRESS && it.storage.hasAudio }

    val searchActive = searching && query.isNotBlank()
    val shown: List<Book> = if (searching) {
        all.filter { LibrarySearch.matches(query, it.title, it.author, it.series) }
    } else {
        filteredBooks(all, filter, author)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = CoverSize.gridMin),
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
                ContinueCard(continueBook, nowState, onOpen = { onOpenBook(continueBook.id) }, onPlay = {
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
                        onClick = { onOpenBook(b.id) }
                    )
                }
            }
        } else {
            items(shown, key = { it.id }) { b ->
                BookTile(b, active = nowId == b.id, onClick = { onOpenBook(b.id) })
            }
            if (!searching && filter == LibraryFilter.ALL) {
                item {
                    GhostTile(
                        title = stringResource(R.string.import_audiobook),
                        hint = stringResource(R.string.import_hint),
                        onClick = onImport
                    )
                }
            }
            if (shown.isEmpty() && (searchActive || (!searching && filter != LibraryFilter.ALL))) {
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
    // As in the prototype, All is about what's next: finished books live under Finished (and in search).
    LibraryFilter.ALL -> all.filter { it.status != BookStatus.FINISHED }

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

@Composable
private fun ContinueCard(book: Book, nowState: State<NowPlaying?>, onOpen: () -> Unit, onPlay: () -> Unit) {
    val c = Theme.colors
    val now = nowState.value
    val isThis = now?.item?.id == book.id
    val position = if (isThis) now!!.positionMs else book.positionMs
    val chapterTitle = if (isThis) now!!.chapter?.title else null
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s4)
    ) {
        CoverImage(book.coverPath, book.title, Modifier.size(CoverSize.row))
        Column(Modifier.weight(1f)) {
            val playing = isThis && now!!.isPlaying
            Text(
                stringResource(if (playing) R.string.now_playing else R.string.library_continue),
                style = Theme.type.label,
                color = c.textMuted
            )
            Text(
                book.title,
                style = Theme.type.titleSm,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    chapterTitle,
                    stringResource(R.string.time_left, hoursMinutes(timeLeftMs(book.durationMs - position, book.speed)))
                ).joinToString(" · "),
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.size(Space.s3))
            ProgressLine(
                if (book.durationMs > 0) position.toFloat() / book.durationMs else 0f,
                active = isThis && now!!.isPlaying
            )
        }
        PlayButton(
            playing = isThis && now!!.isPlaying,
            label = stringResource(if (isThis && now!!.isPlaying) R.string.pause else R.string.play),
            onClick = onPlay,
            size = 48.dp
        )
    }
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
private fun BookTile(book: Book, active: Boolean, seriesNumber: String? = null, onClick: () -> Unit) {
    val c = Theme.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        Box {
            CoverImage(book.coverPath, book.title, Modifier.fillMaxWidth(), dimmed = book.storage == StorageState.FREED)
        }
        val container = LocalContainer.current
        val transfer by remember(book.id, book.storage) {
            if (book.storage == StorageState.DOWNLOADING) {
                container.drive.downloadState(book.id)
            } else {
                container.drive.transferState(book.id)
            }
        }.collectAsState(initial = TransferState.None)
        when {
            transfer is TransferState.Running && book.storage != StorageState.BACKED_UP -> ProgressLine(
                (transfer as TransferState.Running).fraction,
                active = true,
                modifier = Modifier.padding(top = Space.s1)
            )

            book.status == BookStatus.IN_PROGRESS ->
                ProgressLine(book.progress, active = active, modifier = Modifier.padding(top = Space.s1))
        }
        if (book.storage == StorageState.UPLOAD_FAILED) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s1)
            ) {
                Icon(
                    painterResource(R.drawable.ic_alert_triangle),
                    null,
                    tint = c.warning,
                    modifier = Modifier.size(IconSize.xs)
                )
                Text(stringResource(R.string.upload_failed), style = Theme.type.caption, color = c.textMuted)
            }
        }
        Text(
            buildAnnotatedString {
                // In the series view the book's number leads, quietly, as in the prototype.
                if (seriesNumber != null) {
                    withStyle(SpanStyle(color = c.textMuted)) { append(seriesNumber) }
                    append("\u00A0 ")
                }
                append(book.title)
            },
            style = Theme.type.bodyStrong,
            color = c.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val running = transfer as? TransferState.Running
        // Where the audio is comes first, as in the prototype: a freed book says "In Drive" next to the Drive mark,
        // so it is plain to see (and to TalkBack) why it needs a download before it plays.
        val (metaIcon, meta) = when {
            book.storage == StorageState.DOWNLOADING && running != null ->
                R.drawable.ic_download to stringResource(R.string.downloading_pct, (running.fraction * 100).toInt())

            book.storage == StorageState.DOWNLOADING ->
                R.drawable.ic_download to stringResource(R.string.waiting_to_download)

            book.storage == StorageState.FREED -> R.drawable.ic_brand_google_drive to stringResource(R.string.in_drive)

            running != null && book.storage != StorageState.BACKED_UP ->
                R.drawable.ic_cloud_upload to stringResource(R.string.uploading_short, (running.fraction * 100).toInt())

            else -> null to when (book.status) {
                BookStatus.FINISHED -> stringResource(R.string.status_finished)

                BookStatus.IN_PROGRESS -> stringResource(
                    R.string.time_left,
                    hoursMinutes(timeLeftMs(book.durationMs - book.positionMs, book.speed))
                )

                BookStatus.NOT_STARTED -> listOf(book.author, hoursMinutes(book.durationMs))
                    .filter { it.isNotBlank() }.joinToString(" · ")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
            if (metaIcon != null) {
                Icon(painterResource(metaIcon), null, tint = c.textMuted, modifier = Modifier.size(IconSize.xs))
            }
            Text(
                meta,
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
