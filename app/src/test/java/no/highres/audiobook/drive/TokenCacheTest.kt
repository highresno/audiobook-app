package no.highres.audiobook.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TokenCacheTest {
    private var now = 1_000L
    private val cache = TokenCache { now }

    @Test
    fun keepsATokenForItsLifetime() {
        assertNull(cache.get())
        cache.put("t1")
        now += TokenCache.LIFETIME_MS - 1
        assertEquals("t1", cache.get())
        now += 1
        assertNull(cache.get())
    }

    @Test
    fun clearDropsIt() {
        cache.put("t1")
        cache.clear()
        assertNull(cache.get())
    }
}
