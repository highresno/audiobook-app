package no.highres.audiobook.ui.podcasts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.podcast.FeedException
import no.highres.audiobook.podcast.FeedPreview
import no.highres.audiobook.podcast.FeedProblem
import no.highres.audiobook.podcast.PodcastHit
import no.highres.audiobook.podcast.PodcastIds
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.SecondaryButton
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.SmallButton
import no.highres.audiobook.ui.components.fieldColors
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

private const val SEARCH_DELAY_MS = 400L
private val RESULT_COVER = 48.dp

/** Find a podcast with iTunes search, or paste its RSS link. */
@Composable
fun AddPodcastSheet(onDismiss: () -> Unit, onFollowedFromLink: (String) -> Unit) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    Sheet(onDismiss, title = stringResource(R.string.add_podcast)) {
        Segmented(
            listOf(stringResource(R.string.podcast_mode_search), stringResource(R.string.podcast_mode_rss)),
            selected = mode,
            onSelect = { mode = it },
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
        if (mode == 0) SearchPane() else LinkPane(onFollowedFromLink)
    }
}

@Composable
private fun SearchPane() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<PodcastHit>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(setOf<String>()) }
    var followFailed by remember { mutableStateOf(false) }
    val followed by remember { container.db.podcasts().observeBackupKey() }.collectAsState(initial = emptyList())
    val followedIds = followed.map { it.id }.toSet()

    LaunchedEffect(query) {
        if (query.isBlank()) {
            hits = null
            failed = false
            return@LaunchedEffect
        }
        delay(SEARCH_DELAY_MS)
        searching = true
        try {
            hits = container.podcasts.search.search(query)
            failed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            searching = false
        }
    }

    OutlinedTextField(
        query,
        { query = it },
        placeholder = { Text(stringResource(R.string.search_podcasts_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, modifier = Modifier.size(18.dp)) },
        singleLine = true,
        shape = RoundedCornerShape(Radius.full),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s2)
    )
    when {
        searching && hits == null -> Spinner()
        failed -> Note(stringResource(R.string.search_failed))
        followFailed -> Note(stringResource(R.string.follow_failed))
        hits?.isEmpty() == true -> Note(stringResource(R.string.search_no_results))
    }
    LazyColumn(Modifier.heightIn(max = 460.dp)) {
        items(hits.orEmpty(), key = { it.feedUrl }) { hit ->
            val id = PodcastIds.podcastId(hit.feedUrl)
            ResultRow(hit.imageUrl, hit.title, hit.author) {
                when {
                    id in followedIds -> Text(
                        stringResource(R.string.following),
                        style = Theme.type.caption,
                        color = c.textMuted
                    )

                    hit.feedUrl in following -> Spinner(small = true)

                    else -> SmallButton(stringResource(R.string.follow), onClick = {
                        following = following + hit.feedUrl
                        followFailed = false
                        scope.launch {
                            runCatching { container.podcasts.followUrl(hit.feedUrl, hit.imageUrl) }
                                .onFailure { e ->
                                    if (e is CancellationException) throw e
                                    followFailed = true
                                }
                            following = following - hit.feedUrl
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun LinkPane(onFollowed: (String) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val c = Theme.colors
    var link by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var preview by remember { mutableStateOf<FeedPreview?>(null) }
    var following by remember { mutableStateOf(false) }
    val pasteFirst = R.string.paste_link_first

    fun fetch() {
        error = null
        preview = null
        if (link.isBlank()) {
            error = pasteFirst
            return
        }
        loading = true
        scope.launch {
            try {
                preview = container.podcasts.fetch(link)
            } catch (e: FeedException) {
                error = if (e.problem == FeedProblem.NETWORK) R.string.feed_network else R.string.feed_not_found
            } finally {
                loading = false
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        OutlinedTextField(
            link,
            {
                link = it
                error = null
            },
            label = { Text(stringResource(R.string.podcast_mode_rss)) },
            placeholder = { Text(stringResource(R.string.rss_placeholder)) },
            singleLine = true,
            isError = error != null,
            supportingText = {
                Text(
                    stringResource(error ?: R.string.rss_hint),
                    color = if (error != null) c.danger else c.textMuted
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { fetch() }),
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        preview?.let { p ->
            ResultRow(
                p.feed.imageUrl,
                p.feed.title,
                pluralStringResource(R.plurals.feed_preview, p.feed.items.size, p.feed.items.size),
                padding = 0.dp
            ) {
                SmallButton(stringResource(R.string.follow), primary = true, onClick = {
                    // A second tap while following would fail on the first one's row and say "Couldn't follow".
                    if (following) return@SmallButton
                    following = true
                    scope.launch {
                        runCatching { container.podcasts.follow(p) }
                            .onSuccess(onFollowed)
                            .onFailure { e ->
                                if (e is CancellationException) throw e
                                error = R.string.follow_failed
                            }
                        following = false
                    }
                })
            }
        }
        if (loading) {
            Spinner()
        } else {
            SecondaryButton(stringResource(R.string.fetch), onClick = ::fetch, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ResultRow(
    image: String?,
    title: String,
    subtitle: String,
    padding: Dp = Space.s5,
    trailing: @Composable () -> Unit
) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = padding, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        CoverImage(image, title, Modifier.size(RESULT_COVER), corner = Radius.sm)
        Column(Modifier.weight(1f)) {
            Text(title, style = Theme.type.body, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = Theme.type.caption,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing()
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = Theme.type.body,
        color = Theme.colors.textMuted,
        modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
    )
}

@Composable
internal fun Spinner(small: Boolean = false) {
    Box(
        Modifier.then(if (small) Modifier else Modifier.fillMaxWidth().padding(Space.s4)),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = Theme.colors.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(if (small) 20.dp else 28.dp)
        )
    }
}
