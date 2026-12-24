package no.highres.audiobook.stats

import no.highres.audiobook.data.SessionEnd
import no.highres.audiobook.data.SessionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private val min = 60_000L

    private fun row(item: String, at: Long, from: Long, to: Long, end: SessionEnd = SessionEnd.PAUSED) =
        SessionRow(item, "Title $item", at, at + (to - from).coerceAtLeast(1000), from, to, end)

    @Test
    fun aBigMoveBetweenStretchesIsAJumpWithGoBackToWhereItWas() {
        val events = History.events(
            listOf(
                row("b", at = 1_000, from = 0, to = 10 * min, end = SessionEnd.SEEKED),
                row("b", at = 700_000, from = 40 * min, to = 41 * min)
            )
        )
        assertEquals(1, events.size)
        val e = events.single()
        assertEquals(HistoryEvent.Kind.JUMPED_AHEAD, e.kind)
        assertEquals(10 * min, e.goBackMs)
        assertEquals(40 * min, e.toMs)
    }

    @Test
    fun skipsAndSmartRewindAreNotListed() {
        val events = History.events(
            listOf(
                row("b", at = 0, from = 0, to = 10 * min),
                row("b", at = 1_000_000, from = 10 * min - 30_000, to = 20 * min),
                row("b", at = 2_000_000, from = 20 * min + 30_000, to = 25 * min)
            )
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun otherItemsInBetweenDoNotCountAsJumps() {
        val events = History.events(
            listOf(
                row("a", at = 0, from = 0, to = 10 * min),
                row("b", at = 1_000_000, from = 50 * min, to = 60 * min),
                row("a", at = 2_000_000, from = 10 * min, to = 12 * min)
            )
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun sleepTimerStopsAreListedNewestFirst() {
        val events = History.events(
            listOf(
                row("a", at = 0, from = 5 * min, to = 35 * min, end = SessionEnd.SLEEP_TIMER),
                row("a", at = 9_000_000, from = 5 * min, to = 6 * min)
            )
        )
        assertEquals(listOf(HistoryEvent.Kind.JUMPED_BACK, HistoryEvent.Kind.SLEEP_TIMER), events.map { it.kind })
        assertEquals(5 * min, events.last().goBackMs)
    }

    @Test
    fun startingOverAfterFinishingIsNotAJump() {
        val events = History.events(
            listOf(
                row("a", at = 0, from = 50 * min, to = 60 * min, end = SessionEnd.FINISHED),
                row("a", at = 9_000_000, from = 0, to = 1 * min)
            )
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun goBackAfterTheSleepTimerReturnsToWhereTheListenerWasLastAwake() {
        val events = History.events(
            listOf(
                row("a", at = 0, from = 5 * min, to = 65 * min, end = SessionEnd.SLEEP_TIMER).copy(awakeMs = 35 * min)
            )
        )
        assertEquals(35 * min, events.single().goBackMs)
    }
}
