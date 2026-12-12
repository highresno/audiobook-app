package no.highres.audiobook.net

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReadCappedTest {
    @Test
    fun readsEverythingUnderTheLimit() {
        val data = ByteArray(40_000) { it.toByte() }
        assertArrayEquals(data, ByteArrayInputStream(data).readCapped(40_000))
    }

    @Test
    fun stopsAtTheLimit() {
        val data = ByteArray(40_001)
        assertThrows(TooLargeException::class.java) { ByteArrayInputStream(data).readCapped(40_000) }
    }

    @Test
    fun emptyIsFine() {
        assertArrayEquals(ByteArray(0), ByteArrayInputStream(ByteArray(0)).readCapped(10))
    }
}
