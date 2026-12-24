package no.highres.audiobook.ui.you

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ConfirmActions
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.format.fileSize
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * "Free up finished books": takes every finished book off the phone in one go, each only after its copy in Drive is
 * checked (as Free up on a book's page does). Hidden while there is none. The book in the player is left alone.
 */
@Composable
fun FreeUpFinishedRow() {
    val container = LocalContainer.current
    val freeable by remember { container.db.books().observeFreeable() }.collectAsState(initial = emptyList())
    val nowState = container.engine.state.collectAsState()
    val nowId by remember { derivedStateOf { nowState.value?.item?.id } }
    val running by container.freeingUp.collectAsState()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val books = freeable.filter { it.id != nowId }
    if (books.isEmpty()) return
    val size = fileSize(books.sumOf { it.bytes })
    ListRow(
        title = stringResource(if (running) R.string.checking_drive else R.string.free_up_finished),
        subtitle = pluralStringResource(R.plurals.books_and_size, books.size, books.size, size),
        icon = R.drawable.ic_device_mobile,
        onClick = if (running) null else ({ confirm = true })
    )
    if (confirm) {
        Sheet(onDismiss = { confirm = false }, title = stringResource(R.string.free_up_finished)) {
            Text(
                stringResource(R.string.free_up_finished_body, size),
                style = Theme.type.body,
                color = Theme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ConfirmActions(
                stringResource(R.string.free_up_confirm),
                danger = false,
                onCancel = { confirm = false },
                onConfirm = {
                    confirm = false
                    container.appScope.launch { container.freeUpFinished(books) }
                }
            )
        }
    }
}
