package no.highres.audiobook.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import no.highres.audiobook.R
import no.highres.audiobook.stats.ListeningStats
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Last seven days as one number and seven quiet bars (today in accent), then four small figures. */
@Composable
fun StatsSection(stats: ListeningStats) {
    val c = Theme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.s5)) {
        Text(stringResource(R.string.last_seven_days), style = Theme.type.caption, color = c.textMuted)
        Text(hoursMinutes(stats.weekTotalMs), style = Theme.type.display, color = c.text)
        if (stats.isEmpty) {
            Text(
                stringResource(R.string.stats_empty),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(top = Space.s2)
            )
            return@Column
        }
        WeekBars(stats.lastSevenDays)
        Column(Modifier.padding(top = Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                Figure(
                    stats.booksFinishedThisYear.toString(),
                    stringResource(R.string.kpi_books_finished, LocalDate.now().year),
                    Modifier.weight(1f)
                )
                Figure(
                    pluralStringResource(R.plurals.streak_days, stats.streakDays, stats.streakDays),
                    stringResource(R.string.kpi_streak),
                    Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                Figure(
                    hoursMinutes(stats.podcastsThisWeekMs),
                    stringResource(R.string.kpi_podcasts),
                    Modifier.weight(1f)
                )
                Figure(hoursMinutes(stats.savedThisWeekMs), stringResource(R.string.kpi_saved), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeekBars(days: List<Long>) {
    val c = Theme.colors
    val max = days.max().coerceAtLeast(1)
    val today = LocalDate.now()
    val described = stringResource(R.string.week_bars_description, hoursMinutes(days.last()))
    Row(
        Modifier
            .fillMaxWidth()
            .height(Panel.chart)
            .padding(top = Space.s4)
            .semantics { contentDescription = described },
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        days.forEachIndexed { i, ms ->
            val day = today.minusDays((days.size - 1 - i).toLong())
            Column(
                Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((ms.toFloat() / max).coerceIn(MIN_BAR, 1f))
                            .background(
                                if (i == days.lastIndex) c.accent else c.border,
                                RoundedCornerShape(Radius.sm)
                            )
                    )
                }
                Text(
                    day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = Space.s1)
                )
            }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = Theme.type.titleMd, color = Theme.colors.text)
        Text(label, style = Theme.type.caption, color = Theme.colors.textMuted)
    }
}

private const val MIN_BAR = 0.02f
