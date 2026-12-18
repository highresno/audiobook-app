package no.highres.audiobook.ui.book

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.PendingImage
import no.highres.audiobook.metadata.MetadataMatch
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.SmallButton
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.components.fieldColors
import no.highres.audiobook.ui.library.formatIndex
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Digits with at most one decimal point, like 3 or 2.5. */
private val SERIES_NUMBER = Regex("""\d{0,4}(\.\d{0,2})?""")

/** Edit title, author, series and cover. Also shown right after an import so the user can confirm. */
@Composable
fun EditBookSheet(
    book: Book,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.edit_book),
    searchOnOpen: Boolean = false
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author) }
    var series by rememberSaveable { mutableStateOf(book.series.orEmpty()) }
    var number by rememberSaveable { mutableStateOf(book.seriesIndex?.let { formatIndex(it) }.orEmpty()) }
    var genre by rememberSaveable { mutableStateOf(book.genre.orEmpty()) }
    // A new cover is only a preview until Save, so closing the sheet keeps everything as it was. It is copied to
    // the cache at once and kept as a file path, so turning the phone, or Android closing the app, keeps it.
    var pendingCover by rememberSaveable { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            copying = true
            scope.launch {
                PendingImage.copy(context, book.id, uri)?.let { path ->
                    PendingImage.discard(pendingCover)
                    pendingCover = path
                }
                copying = false
            }
        }
    }
    // Closing without Save drops the preview's file.
    val dismiss: () -> Unit = {
        val leftover = pendingCover
        container.appScope.launch { PendingImage.discard(leftover) }
        onDismiss()
    }
    var matches by remember { mutableStateOf<List<MetadataMatch>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf<MetadataMatch?>(null) }
    fun search() {
        searching = true
        scope.launch {
            try {
                matches = container.metadata.search(name, author)
                offline = false
            } catch (_: MetadataSearch.Unreachable) {
                matches = emptyList()
                offline = true
            } finally {
                searching = false
            }
        }
    }
    LaunchedEffect(Unit) { if (searchOnOpen) search() }
    // Downloads a cover found online into the preview. Only the cover: the title and author stay as typed.
    fun takeCover(m: MetadataMatch) {
        val url = m.coverUrl ?: return
        applying = m
        scope.launch {
            try {
                val path = container.metadata.download(url)?.let { bytes -> PendingImage.save(context, book.id, bytes) }
                if (path != null) {
                    PendingImage.discard(pendingCover)
                    pendingCover = path
                } else {
                    // Slow or broken link: say so, instead of silently keeping the old cover.
                    container.toasts.show(
                        Toast(R.string.toast_cover_failed, icon = R.drawable.ic_alert_triangle, inSheet = true)
                    )
                }
            } finally {
                applying = null
            }
        }
    }
    var webSearch by rememberSaveable { mutableStateOf(false) }
    val c = Theme.colors
    val fieldColors = fieldColors()

    Sheet(onDismiss = dismiss, title = title, scrollable = false) {
        // Scrolls and makes room for the keyboard, so Save is always reachable on small phones and with large text.
        val body = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = Space.s5)
        if (webSearch) {
            Column(body, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                CoverWebSearch(
                    initialQuery = listOf(name, author).filter { it.isNotBlank() }.joinToString(" "),
                    applying = applying,
                    onPick = { m ->
                        takeCover(m)
                        webSearch = false
                    },
                    onCancel = { webSearch = false }
                )
            }
        } else {
            Column(body, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Row(
                    Modifier.padding(vertical = Space.s1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s4)
                ) {
                    val preview = pendingCover
                    if (preview == null) {
                        CoverImage(book.coverPath, name, Modifier.size(CoverSize.edit))
                    } else {
                        AsyncImage(
                            model = pendingCoverModel(preview),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(CoverSize.edit).clip(RoundedCornerShape(Radius.md))
                        )
                    }
                    Column {
                        Text(stringResource(R.string.change_cover), style = Theme.type.bodyStrong, color = c.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                            SmallButton(stringResource(R.string.search_the_web), onClick = { webSearch = true })
                            SmallButton(stringResource(R.string.image_from_phone), onClick = {
                                pickCover.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            })
                        }
                    }
                }
                OnlineMatches(
                    matches = matches,
                    offline = offline,
                    searching = searching,
                    applying = applying,
                    onSearch = ::search,
                    onPick = { m ->
                        name = m.title
                        if (m.author.isNotBlank()) author = m.author
                        // A series the match found fills the fields below, where it can be changed or cleared.
                        m.series?.let { found ->
                            series = found
                            number = m.seriesIndex?.let { formatIndex(it) }.orEmpty()
                        }
                        m.genre?.let { genre = it }
                        takeCover(m)
                    }
                )
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text(stringResource(R.string.field_title)) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    author,
                    { author = it },
                    label = { Text(stringResource(R.string.field_author)) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    OutlinedTextField(
                        series,
                        { series = it },
                        label = { Text(stringResource(R.string.field_series)) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        number,
                        { v ->
                            // A Norwegian keyboard types a decimal comma: "2,5" is book 2.5.
                            val typed = v.replace(',', '.')
                            if (typed.matches(SERIES_NUMBER)) number = typed
                        },
                        label = { Text(stringResource(R.string.field_number)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.width(NUMBER_FIELD)
                    )
                }
                // Automatic ambience picks a mood from this (Settings → Playback).
                OutlinedTextField(
                    genre,
                    { genre = it },
                    label = { Text(stringResource(R.string.field_genre)) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                if (saveFailed) {
                    Text(stringResource(R.string.save_failed), style = Theme.type.caption, color = c.warning)
                }
                // Waits for a cover that is still being copied or downloaded, so Save never drops it.
                PrimaryButton(
                    stringResource(R.string.save),
                    enabled = !copying && applying == null,
                    onClick = {
                        // Saved in the app's scope, so closing the sheet never cancels it half-way.
                        container.appScope.launch {
                            val saved = runCatching {
                                pendingCover?.let { cover ->
                                    PendingImage.read(cover)?.let { container.editor.setCoverFromBytes(book.id, it) }
                                    PendingImage.discard(cover)
                                }
                                container.editor.saveDetails(
                                    book.id,
                                    name,
                                    author,
                                    series,
                                    number.toDoubleOrNull(),
                                    genre
                                )
                            }
                            if (saved.isSuccess) onDismiss() else saveFailed = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = Space.s2)
                )
            }
        }
        // Toasts from this sheet show here; the sheet covers the screen's own toast.
        ToastHost(
            container.toasts,
            Modifier.align(Alignment.CenterHorizontally).padding(vertical = Space.s2),
            inSheet = true
        )
    }
}

private fun pendingCoverModel(pending: String): Any = File(pending)

@Composable
private fun OnlineMatches(
    matches: List<MetadataMatch>?,
    offline: Boolean,
    searching: Boolean,
    applying: MetadataMatch?,
    onSearch: () -> Unit,
    onPick: (MetadataMatch) -> Unit
) {
    val c = Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.find_online),
            style = Theme.type.bodyStrong,
            color = c.text,
            modifier = Modifier.weight(1f)
        )
        TextAction(
            stringResource(if (searching) R.string.searching else R.string.search),
            onSearch,
            enabled = !searching
        )
    }
    when {
        matches == null -> Text(
            stringResource(R.string.find_online_hint),
            style = Theme.type.caption,
            color = c.textMuted
        )

        matches.isEmpty() && !searching -> Text(
            stringResource(if (offline) R.string.search_offline else R.string.no_matches),
            style = Theme.type.caption,
            color = c.textMuted
        )

        else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            items(matches) { m ->
                Column(
                    Modifier
                        .width(CoverSize.pick)
                        .clip(RoundedCornerShape(Radius.md))
                        .clickable(role = Role.Button) { onPick(m) },
                    verticalArrangement = Arrangement.spacedBy(Space.s1)
                ) {
                    Box(Modifier.size(CoverSize.pick).clip(RoundedCornerShape(Radius.md)).background(c.surface)) {
                        if (m.coverUrl != null) {
                            AsyncImage(
                                model = m.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().alpha(if (applying == m) 0.4f else 1f)
                            )
                        }
                    }
                    Text(
                        m.title,
                        style = Theme.type.caption,
                        color = c.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOfNotNull(m.author.ifBlank { null }, m.year, m.source.label).joinToString(" · "),
                        style = Theme.type.caption,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    m.series?.let { found ->
                        Text(
                            m.seriesIndex?.let { stringResource(R.string.series_book, found, formatIndex(it)) }
                                ?: found,
                            style = Theme.type.caption,
                            color = c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Wide enough for a series number such as 12.5. */
private val NUMBER_FIELD = 96.dp
