package no.highres.audiobook.ui.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import no.highres.audiobook.R
import no.highres.audiobook.player.QueueOrder

/**
 * Long-press an item of a lazy grid (or a one-column list drawn as a grid) and drag it to a new place. Items whose
 * key is in the order move; others (headers, the add tile) stay put. The new order is handed over on release.
 */
@Stable
class GridReorderState(val grid: LazyGridState, private val onDrop: (List<String>) -> Unit) {
    /** The order while an item is held; null otherwise. */
    var order by mutableStateOf<List<String>?>(null)
        private set
    var dragged by mutableStateOf<String?>(null)
        private set

    /** How far the held item is drawn from its place in the layout. */
    var offset by mutableStateOf(Offset.Zero)
        private set

    fun start(id: String, ids: List<String>) {
        order = ids
        dragged = id
        offset = Offset.Zero
    }

    fun dragBy(delta: Offset) {
        val id = dragged ?: return
        val ids = order ?: return
        offset += delta
        val items = grid.layoutInfo.visibleItemsInfo
        val me = items.firstOrNull { it.key == id } ?: return
        // Right after a move the layout still shows the old order for a frame; wait for it to catch up.
        val shift = me.index - ids.indexOf(id)
        val center = me.offset.toOffset() + Offset(me.size.width / 2f, me.size.height / 2f) + offset
        val target = items.firstOrNull { it.key != id && it.key.toString() in ids && it.contains(center) } ?: return
        val to = ids.indexOf(target.key.toString())
        if (target.index - to != shift) return
        order = QueueOrder.move(ids, ids.indexOf(id), to)
        // The held item now takes the target's place in the layout, so it is drawn from there.
        offset += (me.offset - target.offset).toOffset()
    }

    /** Called while held near an edge: the grid scrolls under the item, and the item stays under the finger. */
    suspend fun scrollAtEdge() {
        val id = dragged ?: return
        val info = grid.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        val top = me.offset.y + offset.y - info.viewportStartOffset
        val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
        val step = QueueOrder.edgeScroll(top, me.size.height.toFloat(), viewport)
        if (step == 0f) return
        val moved = grid.scrollBy(step)
        offset += Offset(0f, moved)
        dragBy(Offset.Zero)
    }

    fun end() {
        val ids = order
        dragged = null
        order = null
        offset = Offset.Zero
        if (ids != null) onDrop(ids)
    }

    /** A move made without dragging (TalkBack). */
    fun drop(ids: List<String>) = onDrop(ids)

    private fun LazyGridItemInfo.contains(p: Offset): Boolean =
        p.x >= offset.x && p.x < offset.x + size.width && p.y >= offset.y && p.y < offset.y + size.height
}

@Composable
fun rememberGridReorder(grid: LazyGridState, onDrop: (List<String>) -> Unit): GridReorderState {
    val drop by rememberUpdatedState(onDrop)
    val state = remember(grid) { GridReorderState(grid) { drop(it) } }
    LaunchedEffect(state.dragged) {
        if (state.dragged == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            state.scrollAtEdge()
        }
    }
    return state
}

/**
 * Makes one item of [ids] draggable: long-press lifts it, dragging moves it, release drops it. TalkBack gets Move
 * earlier and Move later instead.
 */
@Composable
fun Modifier.reorderable(state: GridReorderState, id: String, ids: List<String>): Modifier {
    val haptics = LocalHapticFeedback.current
    val latestIds by rememberUpdatedState(ids)
    val earlier = stringResource(R.string.move_earlier)
    val later = stringResource(R.string.move_later)
    val held = state.dragged == id
    return this
        .zIndex(if (held) 1f else 0f)
        .graphicsLayer {
            if (held) {
                translationX = state.offset.x
                translationY = state.offset.y
                scaleX = HELD_SCALE
                scaleY = HELD_SCALE
            }
        }
        .pointerInput(state, id) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.start(id, latestIds)
                },
                onDrag = { change, amount ->
                    change.consume()
                    state.dragBy(amount)
                },
                onDragEnd = { state.end() },
                onDragCancel = { state.end() }
            )
        }
        .semantics {
            val i = ids.indexOf(id)
            customActions = buildList {
                if (i > 0) {
                    add(
                        CustomAccessibilityAction(earlier) {
                            state.drop(QueueOrder.move(ids, i, i - 1))
                            true
                        }
                    )
                }
                if (i in 0 until ids.size - 1) {
                    add(
                        CustomAccessibilityAction(later) {
                            state.drop(QueueOrder.move(ids, i, i + 1))
                            true
                        }
                    )
                }
            }
        }
}

/** A held item grows a little, so it reads as lifted off the page. */
private const val HELD_SCALE = 1.04f
