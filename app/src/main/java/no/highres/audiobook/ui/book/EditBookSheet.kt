package no.highres.audiobook.ui.book

import android.net.Uri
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.metadata.MetadataMatch
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.library.formatIndex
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
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author) }
    var series by rememberSaveable { mutableStateOf(book.series.orEmpty()) }
    var number by rememberSaveable { mutableStateOf(book.seriesIndex?.let { formatIndex(it) }.orEmpty()) }
    // A new cover is only a preview until Save, so closing the sheet keeps everything as it was.
    var pendingCover by remember { mutableStateOf<Any?>(null) }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pendingCover = uri
    }
    var matches by remember { mutableStateOf<List<MetadataMatch>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf<MetadataMatch?>(null) }
    fun search() {
        searching = true
        scope.launch {
            matches = container.metadata.search(name, author)
            searching = false
        }
    }
    LaunchedEffect(Unit) { if (searchOnOpen) search() }
    val c = Theme.colors
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.borderControl,
        focusedLabelColor = c.accent,
        unfocusedLabelColor = c.textMuted,
        cursorColor = c.accent,
        focusedTextColor = c.text,
        unfocusedTextColor = c.text
    )

    Sheet(onDismiss = onDismiss, title = title) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.s5),
            verticalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(Radius.md))
                    .clickable(role = Role.Button) {
                        pickCover.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .padding(vertical = Space.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s4)
            ) {
                val preview = pendingCover
                if (preview == null) {
                    CoverImage(book.coverPath, name, Modifier.size(72.dp))
                } else {
                    AsyncImage(
                        model = preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(Radius.md))
                    )
                }
                Column {
                    Text(stringResource(R.string.change_cover), style = Theme.type.bodyStrong, color = c.accent)
                    Text(stringResource(R.string.change_cover_hint), style = Theme.type.caption, color = c.textMuted)
                }
            }
            OnlineMatches(
                matches = matches,
                searching = searching,
                applying = applying,
                onSearch = ::search,
                onPick = { m ->
                    name = m.title
                    if (m.author.isNotBlank()) author = m.author
                    val url = m.coverUrl
                    if (url != null) {
                        applying = m
                        scope.launch {
                            container.metadata.download(url)?.let { pendingCover = it }
                            applying = null
                        }
                    }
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
                    { v -> if (v.matches(SERIES_NUMBER)) number = v },
                    label = { Text(stringResource(R.string.field_number)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier.size(width = 96.dp, height = 64.dp)
                )
            }
            PrimaryButton(
                stringResource(R.string.save),
                onClick = {
                    scope.launch {
                        when (val cover = pendingCover) {
                            is Uri -> container.editor.setCoverFromUri(book.id, cover)
                            is ByteArray -> container.editor.setCoverFromBytes(book.id, cover)
                        }
                        container.editor.saveDetails(book.id, name, author, series, number.toDoubleOrNull())
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = Space.s2)
            )
        }
    }
}

@Composable
private fun OnlineMatches(
    matches: List<MetadataMatch>?,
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
        Text(
            stringResource(if (searching) R.string.searching else R.string.search),
            style = Theme.type.bodyStrong,
            color = if (searching) c.textMuted else c.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(Radius.sm))
                .clickable(enabled = !searching, role = Role.Button, onClick = onSearch)
                .padding(Space.s2)
        )
    }
    when {
        matches == null -> Text(
            stringResource(R.string.find_online_hint),
            style = Theme.type.caption,
            color = c.textMuted
        )

        matches.isEmpty() && !searching -> Text(
            stringResource(R.string.no_matches),
            style = Theme.type.caption,
            color = c.textMuted
        )

        else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            items(matches) { m ->
                Column(
                    Modifier
                        .width(112.dp)
                        .clip(RoundedCornerShape(Radius.md))
                        .clickable(role = Role.Button) { onPick(m) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(Modifier.size(112.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface)) {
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
                }
            }
        }
    }
}
