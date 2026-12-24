package no.highres.audiobook.ui.favourites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.EpisodeWithPodcast
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.podcasts.dayText
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Favourite episodes of every podcast, the newest favourite first. Tap to play; the heart takes one off. */
@Composable
fun FavouritesSheet(onPlaying: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val favourites by remember { container.db.podcasts().observeFavourites() }.collectAsState(initial = null)
    Sheet(onDismiss, title = stringResource(R.string.favourites), scrollable = false) {
        val list = favourites ?: return@Sheet
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.favourites_empty),
                style = Theme.type.body,
                color = Theme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
            )
        }
        LazyColumn(Modifier.heightIn(max = Panel.listMax)) {
            items(list, key = { it.episode.id }) { f ->
                FavouriteListRow(
                    f,
                    onPlay = {
                        container.appScope.launch {
                            if (container.engine.load(f.episode.id, play = true)) onPlaying()
                        }
                    },
                    onRemove = {
                        val at = f.episode.favouritedAt
                        container.appScope.launch { container.podcasts.setFavourite(f.episode.id, false) }
                        container.toasts.show(
                            Toast(
                                R.string.toast_removed_from_favourites,
                                text = f.episode.title,
                                icon = R.drawable.ic_heart,
                                undo = { container.podcasts.setFavouritedAt(f.episode.id, at) },
                                inSheet = true
                            )
                        )
                    }
                )
            }
        }
        // Toasts from inside this sheet show here; the sheet would cover the screen's own toast.
        ToastHost(
            container.toasts,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.s2),
            inSheet = true
        )
    }
}

@Composable
private fun FavouriteListRow(f: EpisodeWithPodcast, onPlay: () -> Unit, onRemove: () -> Unit) {
    val c = Theme.colors
    val e = f.episode
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onPlay)
            .padding(start = Space.s5, end = Space.s2, top = Space.s2, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        CoverImage(f.artwork, f.podcastTitle, Modifier.size(CoverSize.mini), corner = Radius.sm)
        Column(Modifier.weight(1f)) {
            Text(e.title, style = Theme.type.body, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val day = dayText(e.publishedAt)
            Text(
                if (day.isBlank()) f.podcastTitle else stringResource(R.string.favourite_episode, f.podcastTitle, day),
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconAction(
            R.drawable.ic_heart_filled,
            stringResource(R.string.remove_from_favourites),
            onRemove,
            tint = c.accent
        )
    }
}
