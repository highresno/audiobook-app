package no.highres.audiobook.ui.favourites

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Toast

/**
 * "Add to favourites" or "Remove from favourites" for one episode, in its sheet and in the player's More. Shows a
 * toast with Undo, then closes the sheet through [onDone].
 */
@Composable
fun FavouriteRow(episodeId: String, title: String, favouritedAt: Long?, onDone: () -> Unit) {
    val container = LocalContainer.current
    val favourite = favouritedAt != null
    ListRow(
        stringResource(if (favourite) R.string.remove_from_favourites else R.string.add_to_favourites),
        icon = if (favourite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
        onClick = {
            container.appScope.launch { container.podcasts.setFavourite(episodeId, !favourite) }
            container.toasts.show(
                Toast(
                    if (favourite) R.string.toast_removed_from_favourites else R.string.toast_added_to_favourites,
                    text = title,
                    icon = if (favourite) R.drawable.ic_heart else R.drawable.ic_heart_filled,
                    // Undo puts back the same time, so the episode keeps its place in Favourites.
                    undo = { container.podcasts.setFavouritedAt(episodeId, favouritedAt) }
                )
            )
            onDone()
        }
    )
}
