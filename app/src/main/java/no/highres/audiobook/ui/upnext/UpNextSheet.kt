package no.highres.audiobook.ui.upnext

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.QueueEntry
import no.highres.audiobook.player.QueueOrder
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

private val ROW_COVER = 44.dp

/**
 * Up next: books and episodes that play when the current item ends. Play now, remove, and long-press a row to
 * drag it to a new place (TalkBack gets Move up and Move down).
 */
@Composable
fun UpNextSheet(onPlaying: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val entries by remember { container.upNext.entries }.collectAsState(initial = null)
    var cantPlay by remember { mutableStateOf(false) }
    // The list scrolls itself; a second scroll around it would fight the drag to reorder.
    Sheet(onDismiss, title = stringResource(R.string.up_next), scrollable = false) {
        val list = entries ?: return@Sheet
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.up_next_empty),
                style = Theme.type.body,
                color = Theme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
            )
            // Undo of the last item taken out stays reachable.
            SheetToast()
            return@Sheet
        }
        if (cantPlay) {
            Text(
                stringResource(R.string.up_next_cant_play),
                style = Theme.type.caption,
                color = Theme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
        }
        QueueList(
            list,
            onPlay = { id ->
                container.appScope.launch {
                    // Only a start that worked takes it out of Up next; a book in Drive only stays queued.
                    if (container.engine.load(id, play = true)) {
                        cantPlay = false
                        container.upNext.remove(id)
                        onPlaying()
                    } else {
                        cantPlay = true
                    }
                }
            },
            onRemove = { id ->
                val index = list.indexOfFirst { it.itemId == id }
                container.appScope.launch { container.upNext.remove(id) }
                container.toasts.show(
                    Toast(
                        R.string.toast_removed_from_up_next,
                        icon = R.drawable.ic_playlist,
                        undo = { container.upNext.putBack(id, index) },
                        inSheet = true
                    )
                )
            },
            onMove = { from, to -> container.appScope.launch { container.upNext.move(from, to) } }
        )
        SheetToast()
    }
}

/** Toasts from inside this sheet show here; the sheet would cover the screen's own toast. */
@Composable
private fun ColumnScope.SheetToast() {
    ToastHost(
        LocalContainer.current.toasts,
        Modifier.align(Alignment.CenterHorizontally).padding(top = Space.s2),
        inSheet = true
    )
}

@Composable
private fun QueueList(
    list: List<QueueEntry>,
    onPlay: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    // Shown order, moved at once on drop so the row doesn't jump back while the database catches up.
    var shown by remember(list) { mutableStateOf(list) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowPx by remember { mutableFloatStateOf(0f) }
    var viewportPx by remember { mutableFloatStateOf(0f) }
    val scroll = rememberScrollState()
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)

    fun move(from: Int, to: Int) {
        val moved = shown.map { it.itemId }.let { QueueOrder.move(it, from, to) }
        if (moved == shown.map { it.itemId }) return
        shown = moved.mapNotNull { id -> shown.firstOrNull { it.itemId == id } }
        onMove(from, to)
    }

    // While a row is held near the top or bottom edge, the list scrolls under it, so a long queue can be reordered
    // end to end. The row moves with the scroll, so it stays under the finger.
    LaunchedEffect(dragged) {
        val id = dragged ?: return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val index = shown.indexOfFirst { it.itemId == id }
            if (index < 0) break
            val top = index * rowPx + offset - scroll.value
            val step = QueueOrder.edgeScroll(top, rowPx, viewportPx)
            if (step != 0f) offset += scroll.scrollBy(step)
        }
    }

    Column(
        Modifier
            .heightIn(max = Panel.listMax)
            .onSizeChanged { viewportPx = it.height.toFloat() }
            .verticalScroll(scroll)
    ) {
        shown.forEachIndexed { index, entry ->
            key(entry.itemId) {
                val isDragged = dragged == entry.itemId
                QueueRow(
                    entry,
                    onPlay = { onPlay(entry.itemId) },
                    onRemove = { onRemove(entry.itemId) },
                    modifier = Modifier
                        .onSizeChanged { rowPx = it.height.toFloat() }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragged) offset else 0f }
                        .background(if (isDragged) Theme.colors.surfaceOverlay else Color.Transparent)
                        .pointerInput(entry.itemId, shown) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    dragged = entry.itemId
                                    offset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                },
                                onDragEnd = {
                                    val from = shown.indexOfFirst { it.itemId == entry.itemId }
                                    move(from, QueueOrder.dropIndex(from, offset, rowPx, shown.size))
                                    dragged = null
                                    offset = 0f
                                },
                                onDragCancel = {
                                    dragged = null
                                    offset = 0f
                                }
                            )
                        }
                        .semantics {
                            customActions = buildList {
                                if (index > 0) {
                                    add(
                                        CustomAccessibilityAction(moveUp) {
                                            move(index, index - 1)
                                            true
                                        }
                                    )
                                }
                                if (index < shown.size - 1) {
                                    add(
                                        CustomAccessibilityAction(moveDown) {
                                            move(index, index + 1)
                                            true
                                        }
                                    )
                                }
                            }
                        }
                )
            }
        }
    }
}

@Composable
private fun QueueRow(entry: QueueEntry, onPlay: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val c = Theme.colors
    // Time left at the item's own speed, like everywhere else; nothing when the length isn't known yet.
    val left = entry.remainingMs?.let { hoursMinutes(timeLeftMs(it, entry.speed)) }
    Row(
        modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s2, top = Space.s2, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3)
    ) {
        CoverImage(entry.artwork, entry.title, Modifier.size(ROW_COVER), corner = Radius.sm)
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = Theme.type.body, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    entry.isEpisode && left != null -> stringResource(R.string.up_next_episode, entry.subtitle, left)
                    entry.isEpisode -> entry.subtitle
                    left != null -> stringResource(R.string.up_next_book, left)
                    else -> stringResource(R.string.up_next_book_plain)
                },
                style = Theme.type.caption,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconAction(R.drawable.ic_player_play, stringResource(R.string.play_now), onPlay)
        IconAction(R.drawable.ic_x, stringResource(R.string.remove_from_up_next), onRemove, tint = c.textMuted)
    }
}
