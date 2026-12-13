package no.highres.audiobook.ui.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.metadata.MetadataMatch
import no.highres.audiobook.metadata.MetadataSearch
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.SearchField
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * "Search the web" for a cover, inside the Edit sheet: any words, answered with covers from Google Books, Apple
 * Books and Open Library, three to a row. A tap takes that cover only; the title and author stay as they are.
 */
@Composable
fun CoverWebSearch(
    initialQuery: String,
    applying: MetadataMatch?,
    onPick: (MetadataMatch) -> Unit,
    onCancel: () -> Unit
) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    var query by rememberSaveable { mutableStateOf(initialQuery.trim()) }
    var results by remember { mutableStateOf<List<MetadataMatch>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    fun search() {
        if (query.isBlank() || searching) return
        searching = true
        scope.launch {
            try {
                results = container.metadata.covers(query)
                offline = false
            } catch (_: MetadataSearch.Unreachable) {
                results = emptyList()
                offline = true
            } finally {
                searching = false
            }
        }
    }
    LaunchedEffect(Unit) { search() }

    Row(verticalAlignment = Alignment.CenterVertically) {
        SearchField(
            query,
            { query = it },
            hint = stringResource(R.string.cover_search_hint),
            modifier = Modifier.weight(1f),
            onSearch = ::search
        )
        TextAction(stringResource(R.string.cancel), onCancel)
    }
    val shown = results
    when {
        searching && shown == null -> Text(
            stringResource(R.string.searching),
            style = Theme.type.caption,
            color = c.textMuted
        )

        shown != null && shown.isEmpty() && !searching -> Text(
            stringResource(if (offline) R.string.search_offline else R.string.cover_search_empty),
            style = Theme.type.caption,
            color = c.textMuted
        )

        shown != null -> Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            // Rows of three in a plain column: the Edit sheet already scrolls, so a lazy grid can't sit inside it.
            shown.chunked(COVERS_PER_ROW).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    row.forEach { m -> CoverCandidate(m, dimmed = applying == m, onPick = { onPick(m) }) }
                    repeat(COVERS_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.CoverCandidate(
    m: MetadataMatch,
    dimmed: Boolean,
    onPick: () -> Unit
) {
    val c = Theme.colors
    val label = stringResource(R.string.cover_from, m.source.label)
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onPick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(Radius.md))
                .background(c.surface)
        ) {
            AsyncImage(
                model = m.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(if (dimmed) DIMMED_ALPHA else 1f)
            )
        }
        Text(
            m.source.label,
            style = Theme.type.caption,
            color = c.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = Space.s1)
        )
    }
}

private const val COVERS_PER_ROW = 3
private const val DIMMED_ALPHA = 0.4f
