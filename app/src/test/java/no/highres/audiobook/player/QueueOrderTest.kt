package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueOrderTest {
    private val ids = listOf("a", "b", "c", "d")

    @Test
    fun movesDownAndUp() {
        assertEquals(listOf("b", "c", "a", "d"), QueueOrder.move(ids, 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), QueueOrder.move(ids, 3, 0))
        assertEquals(listOf("a", "c", "b", "d"), QueueOrder.move(ids, 1, 2))
    }

    @Test
    fun outOfRangeOrSameIndexChangesNothing() {
        assertEquals(ids, QueueOrder.move(ids, 1, 1))
        assertEquals(ids, QueueOrder.move(ids, -1, 2))
        assertEquals(ids, QueueOrder.move(ids, 0, 4))
        assertEquals(emptyList<String>(), QueueOrder.move(emptyList(), 0, 0))
    }

    @Test
    fun dropIndexPassesANeighbourAfterHalfARow() {
        assertEquals(1, QueueOrder.dropIndex(1, 20f, 100f, 4))
        assertEquals(2, QueueOrder.dropIndex(1, 60f, 100f, 4))
        assertEquals(3, QueueOrder.dropIndex(1, 160f, 100f, 4))
        assertEquals(0, QueueOrder.dropIndex(1, -60f, 100f, 4))
        assertEquals(1, QueueOrder.dropIndex(1, -40f, 100f, 4))
    }

    @Test
    fun dropIndexStaysInsideTheList() {
        assertEquals(3, QueueOrder.dropIndex(2, 900f, 100f, 4))
        assertEquals(0, QueueOrder.dropIndex(2, -900f, 100f, 4))
        assertEquals(2, QueueOrder.dropIndex(2, 50f, 0f, 4))
    }

    @Test
    fun theItemThatJustEndedIsNeverStartedAgain() {
        val (next, done) = QueueOrder.afterEnd(ids, endedId = "b")
        assertEquals(listOf("a", "c", "d"), next)
        assertEquals(listOf("b"), done)
    }

    @Test
    fun withNothingEndedEveryQueuedItemMayStart() {
        assertEquals(ids to emptyList<String>(), QueueOrder.afterEnd(ids, endedId = null))
    }

    @Test
    fun aHeldRowScrollsTheListOnlyNearItsEdges() {
        // Rows 100 px tall in a 600 px list.
        assertEquals(0f, QueueOrder.edgeScroll(250f, 100f, 600f), 0f)
        assertTrue(QueueOrder.edgeScroll(20f, 100f, 600f) < 0f)
        assertTrue(QueueOrder.edgeScroll(480f, 100f, 600f) > 0f)
        // Never faster than a sixth of a row a frame, even when held past the edge.
        assertEquals(-100f / 6, QueueOrder.edgeScroll(-300f, 100f, 600f), 0.001f)
        // A list too short to scroll by edges never does.
        assertEquals(0f, QueueOrder.edgeScroll(0f, 100f, 150f), 0f)
    }
}
