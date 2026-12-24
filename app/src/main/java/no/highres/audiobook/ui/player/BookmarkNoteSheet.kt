package no.highres.audiobook.ui.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.fieldColors
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** A bookmark just added, whose toast's "Add note" was tapped. [place] is its chapter and time. */
data class NewBookmark(val id: Long, val isEpisode: Boolean, val place: String)

/**
 * The note for a bookmark just added. What was written is kept however the sheet goes away: Done, a swipe down,
 * Back or a tap outside.
 */
@Composable
fun BookmarkNoteSheet(bookmark: NewBookmark, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var note by rememberSaveable(bookmark.id) { mutableStateOf("") }
    val written by rememberUpdatedState(note)
    DisposableEffect(bookmark.id) {
        onDispose {
            val text = written.trim()
            if (text.isNotEmpty()) {
                container.appScope.launch { container.bookmarks.setNote(bookmark.id, bookmark.isEpisode, text) }
            }
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(bookmark.id) { runCatching { focus.requestFocus() } }
    Sheet(onDismiss, title = stringResource(R.string.bookmark_note)) {
        Text(
            bookmark.place,
            style = Theme.type.caption,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5)
        )
        OutlinedTextField(
            note,
            { note = it },
            label = { Text(stringResource(R.string.note)) },
            placeholder = { Text(stringResource(R.string.note_placeholder)) },
            minLines = 3,
            colors = fieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.s5, vertical = Space.s3)
                .imePadding()
                .focusRequester(focus)
        )
        PrimaryButton(
            stringResource(R.string.done),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
}
