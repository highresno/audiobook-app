package no.highres.audiobook.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SkipRulesTest {
    @Test
    fun skipsNormallyAwayFromTheEnd() = assertEquals(40_000L, SkipRules.forwardTarget(10_000, 30_000, 600_000))

    @Test
    fun stopsJustBeforeTheEnd() = assertEquals(599_000L, SkipRules.forwardTarget(590_000, 30_000, 600_000))

    @Test
    fun neverMovesBackInTheLastSecond() = assertEquals(599_500L, SkipRules.forwardTarget(599_500, 30_000, 600_000))

    @Test
    fun unknownLengthSkipsTheWholeWay() = assertEquals(40_000L, SkipRules.forwardTarget(10_000, 30_000, 0))
}
