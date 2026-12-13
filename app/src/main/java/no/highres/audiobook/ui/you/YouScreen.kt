package no.highres.audiobook.ui.you

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import no.highres.audiobook.R
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.stats.Stats
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun YouScreen(onOpenPlayer: () -> Unit, onOpenSettings: () -> Unit) {
    val container = LocalContainer.current
    val c = Theme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s2, top = Space.s4, bottom = Space.s2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.tab_you),
                style = Theme.type.largeTitle,
                color = c.text,
                modifier = Modifier.weight(1f).padding(vertical = Space.s2).semantics { heading() }
            )
            // Settings has one way in, the row below, as the prototype's You tab has no header buttons.
        }
        val since = remember { System.currentTimeMillis() - STATS_DAYS * DAY_MS }
        // Recomputed when listening is saved and when the day changes, so "today" is never yesterday.
        val stats by remember {
            // Worked out off the main thread: a year of listening is thousands of rows, saved every few seconds.
            val notFinished = container.db.books().observeAll()
                .map { books -> books.filter { it.status != BookStatus.FINISHED }.map { it.id }.toSet() }
                .distinctUntilChanged()
            combine(container.db.sessions().observeSince(since), notFinished, dayChanges()) { sessions, open, _ ->
                Stats.compute(sessions, System.currentTimeMillis(), ZoneId.systemDefault(), open)
            }.conflate().flowOn(Dispatchers.Default).distinctUntilChanged()
        }.collectAsState(initial = null)
        stats?.let { StatsSection(it) }
        val history = rememberHistory(limit = YOU_HISTORY_LIMIT)
        if (!history.isNullOrEmpty()) {
            SectionTitle(stringResource(R.string.history))
            Group { HistoryRows(history, showTitle = true, onWentBack = onOpenPlayer) }
        }
        DriveStatusSection()
        // One calm way into everything that is set once and rarely changed.
        Group(Modifier.padding(top = Space.s8)) {
            ListRow(
                title = stringResource(R.string.settings),
                subtitle = stringResource(R.string.settings_entry_hint),
                icon = R.drawable.ic_settings,
                onClick = onOpenSettings
            ) {
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    null,
                    tint = c.textMuted,
                    modifier = Modifier.size(IconSize.sm)
                )
            }
        }
        Spacer(Modifier.height(Space.s8))
    }
}

/** A section heading on the You tab and in Settings, with room above it. */
@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        // A quiet label over its group, as in the prototype: the groups carry the structure, not loud headings.
        style = Theme.type.small.copy(fontWeight = FontWeight.Medium),
        color = Theme.colors.textMuted,
        modifier = Modifier
            .padding(start = Space.s5, end = Space.s5, top = Space.s8, bottom = Space.s2)
            .semantics { heading() }
    )
}

private const val STATS_DAYS = 400L
private const val DAY_MS = 24 * 60 * 60 * 1000L
private const val YOU_HISTORY_LIMIT = 4

/** Emits today's date, and again each time the day changes. */
private fun dayChanges(): Flow<LocalDate> = flow {
    while (true) {
        emit(LocalDate.now())
        delay(DAY_CHECK_MS)
    }
}.distinctUntilChanged()

private const val DAY_CHECK_MS = 60_000L
