package no.highres.audiobook.podcast

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The episode download loop against a fake podcast host: odd servers must neither lose nor re-fetch an episode. */
class EpisodeFetchTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private lateinit var part: File
    private lateinit var meta: File
    private val fetch = EpisodeFetch(OkHttpClient(), "test")
    private val audio = ByteArray(200_000) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        dir = Files.createTempDirectory("episode-fetch").toFile()
        part = File(dir, "e.mp3.part")
        meta = File(dir, "e.mp3.meta")
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private val url get() = server.url("/e.mp3").toString()

    private fun chunked(bytes: ByteArray) = MockResponse().setChunkedBody(Buffer().write(bytes), 8192)

    @Test
    fun `a body with no length and no version is kept, not thrown away`() = runTest {
        server.enqueue(chunked(audio))
        fetch.download(url, part, meta)
        assertArrayEquals(audio, part.readBytes())
        // Nothing lets the app ask about the same file, so it doesn't ask again.
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a server that ignores Range while checking is not downloaded twice`() = runTest {
        server.enqueue(chunked(audio).setHeader("ETag", "\"v1\""))
        // The check asks for what follows; the server sends the whole file again, same version.
        server.enqueue(chunked(audio).setHeader("ETag", "\"v1\""))
        fetch.download(url, part, meta)
        assertArrayEquals(audio, part.readBytes())
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val check = server.takeRequest()
        assertEquals("bytes=${audio.size}-", check.getHeader("Range"))
        assertEquals("\"v1\"", check.getHeader("If-Range"))
        // Only the first answer's body was read.
        assertEquals(audio.size.toLong(), part.length())
    }

    @Test
    fun `a check answered with 416 means the episode was complete`() = runTest {
        server.enqueue(chunked(audio).setHeader("ETag", "\"v1\""))
        server.enqueue(MockResponse().setResponseCode(416))
        fetch.download(url, part, meta)
        assertArrayEquals(audio, part.readBytes())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a 416 for a part file of the wrong size starts over`() = runTest {
        part.writeBytes(audio.copyOf(1000))
        meta.writeText(PartMeta(url, "\"v1\"", null, audio.size.toLong()).encode())
        server.enqueue(MockResponse().setResponseCode(416))
        server.enqueue(MockResponse().setBody(Buffer().write(audio)).setHeader("ETag", "\"v1\""))
        fetch.download(url, part, meta)
        assertArrayEquals(audio, part.readBytes())
        assertEquals("bytes=1000-", server.takeRequest().getHeader("Range"))
        assertNull(server.takeRequest().getHeader("Range"))
    }

    @Test
    fun `a cut-off body fails and the next try continues where it stopped`() = runTest {
        server.enqueue(
            MockResponse().setBody(Buffer().write(audio)).setHeader("ETag", "\"v1\"")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        try {
            fetch.download(url, part, meta)
            fail("A cut-off download must not count as finished")
        } catch (_: IOException) {
        }
        val have = part.length().toInt()
        assertTrue(have < audio.size)

        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes $have-${audio.size - 1}/${audio.size}")
                .setBody(Buffer().write(audio.copyOfRange(have, audio.size)))
        )
        fetch.download(url, part, meta)
        assertArrayEquals(audio, part.readBytes())
        server.takeRequest()
        val resume = server.takeRequest()
        assertEquals("bytes=$have-", resume.getHeader("Range"))
        assertEquals("\"v1\"", resume.getHeader("If-Range"))
    }

    @Test
    fun `a web page instead of audio is never saved as the episode`() = runTest {
        repeat(4) {
            server.enqueue(
                MockResponse().setBody(
                    "<html>Log in to Wi-Fi</html>"
                ).setHeader("Content-Type", "text/html; charset=utf-8")
            )
        }
        try {
            fetch.download(url, part, meta)
            fail("A web page must not count as a download")
        } catch (_: IOException) {
        }
        assertTrue(!part.exists() || part.length() == 0L)
    }

    @Test
    fun `only text and html content types count as a page`() {
        assertTrue(EpisodeFetch.looksLikePage("text/html; charset=utf-8"))
        assertTrue(EpisodeFetch.looksLikePage("application/xhtml+xml"))
        assertTrue(!EpisodeFetch.looksLikePage("audio/mpeg"))
        assertTrue(!EpisodeFetch.looksLikePage("application/octet-stream"))
        assertTrue(!EpisodeFetch.looksLikePage(null))
    }
}
