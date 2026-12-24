package no.highres.audiobook.ui.you

import android.text.format.DateFormat
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.stats.History
import no.highres.audiobook.stats.HistoryEvent
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.SmallButton
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.podcasts.dayText
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** How far back History looks. */
private const val HISTORY_DAYS = 30L

/** History events, newest first, for one item or for everything. */
@Composable
fun rememberHistory(itemId: String? = null, limit: Int = Int.MAX_VALUE): List<HistoryEvent>? {
    val container = LocalContainer.current
    val since = remember { System.currentTimeMillis() - HISTORY_DAYS * 24 * 60 * 60 * 1000 }
    val events by remember(itemId, limit) {
        container.db.sessions().observeRows(since).map { rows ->
            History.events(if (itemId == null) rows else rows.filter { it.itemId == itemId }, limit)
        }
            // Room sends new rows every few seconds while listening; work them out off the main thread.
            .conflate()
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    return events
}

/** Rows of History: what happened, when, in which item, and Go back. */
@Composable
fun HistoryRows(
    events: List<HistoryEvent>,
    showTitle: Boolean,
    onWentBack: () -> Unit,
    /** Shown in a sheet, so a note about a Go back that failed shows there too. */
    inSheet: Boolean = false
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    // The phone's own 12- or 24-hour clock.
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    for (e in events) {
        val what = when (e.kind) {
            HistoryEvent.Kind.JUMPED_AHEAD -> stringResource(R.string.history_ahead, hoursMinutes(e.toMs - e.goBackMs))
            HistoryEvent.Kind.JUMPED_BACK -> stringResource(R.string.history_back, hoursMinutes(e.goBackMs - e.toMs))
            HistoryEvent.Kind.SLEEP_TIMER -> stringResource(R.string.history_sleep)
        }
        val time = timeFormat.format(Date(e.atMs))
        ListRow(
            title = what,
            subtitle = listOfNotNull(
                stringResource(R.string.history_when, dayText(e.atMs), time),
                e.title.takeIf { showTitle }
            ).joinToString(" · ")
        ) {
            SmallButton(stringResource(R.string.go_back), onClick = {
                container.appScope.launch {
                    if (container.engine.playAt(e.itemId, e.goBackMs)) {
                        onWentBack()
                    } else {
                        container.toasts.show(
                            Toast(
                                R.string.cant_go_back,
                                text = e.title,
                                icon = R.drawable.ic_alert_triangle,
                                inSheet = inSheet
                            )
                        )
                    }
                }
            })
        }
    }
}

/** History of one item (from the player), or of everything when [itemId] is null (from You), each with Go back. */
@Composable
fun HistorySheet(itemId: String?, onWentBack: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val events = rememberHistory(itemId, limit = if (itemId == null) ALL_LIMIT else ITEM_LIMIT)
    Sheet(onDismiss, title = stringResource(R.string.history)) {
        val list = events ?: return@Sheet
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.history_empty),
                style = Theme.type.body,
                color = Theme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s3)
            )
            return@Sheet
        }
        HistoryRows(list, showTitle = itemId == null, onWentBack = onWentBack, inSheet = true)
        ToastHost(
            container.toasts,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.s2),
            inSheet = true
        )
    }
}

private const val ITEM_LIMIT = 8
private const val ALL_LIMIT = 40
