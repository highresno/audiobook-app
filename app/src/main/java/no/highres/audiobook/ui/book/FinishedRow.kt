package no.highres.audiobook.ui.book

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Toast

/** "Mark as finished" or "not finished" for a book, with Undo. In the book page's More and the player's. */
@Composable
fun FinishedRow(bookId: String, title: String, finished: Boolean, onDone: () -> Unit) {
    val container = LocalContainer.current
    ListRow(
        stringResource(if (finished) R.string.mark_unfinished else R.string.mark_finished),
        icon = R.drawable.ic_circle_check,
        onClick = {
            var place = 0L
            container.appScope.launch {
                place = container.bookPlace(bookId)
                container.setBookFinished(bookId, !finished)
            }
            container.toasts.show(
                Toast(
                    if (finished) R.string.toast_marked_unfinished else R.string.toast_marked_finished,
                    text = title,
                    undo = { container.restoreBook(bookId, finished, place) }
                )
            )
            onDone()
        }
    )
}
