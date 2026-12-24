package no.highres.audiobook.drive

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Drive client against a fake Drive server: parsing, the resumable upload protocol and resumed downloads.
 * Requests to Google's hosts are sent to the local server instead.
 */
class DriveApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: DriveApi
    private val invalidated = mutableListOf<String>()
    private var tokenCount = 0
    private lateinit var dir: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/")
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val r = chain.request()
                val url = if (r.url.host.endsWith("googleapis.com")) {
                    r.url.newBuilder().scheme("http").host(base.host).port(base.port).build()
                } else {
                    r.url
                }
                chain.proceed(r.newBuilder().url(url).build())
            }
            .build()
        api = DriveApi(
            token = { "token-" + ++tokenCount },
            invalidate = { invalidated += it },
            http = client
        )
        dir = Files.createTempDirectory("drive-api-test").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun json(code: Int = 200, body: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `a file in the trash is not a backup`() = runTest {
        server.enqueue(json(body = """{"id":"f1","name":"01.mp3","md5Checksum":"abc","size":"10","trashed":true}"""))
        assertNull(api.getFile("f1"))
    }

    @Test
    fun `a file that is there is read with its size and checksum`() = runTest {
        server.enqueue(json(body = """{"id":"f1","name":"01.mp3","md5Checksum":"abc","size":"10","trashed":false}"""))
        val f = api.getFile("f1")
        assertEquals(DriveFile("f1", "01.mp3", "abc", 10L, false), f)
        val request = server.takeRequest()
        assertEquals("Bearer token-1", request.getHeader("Authorization"))
        assertTrue(request.path!!.contains("trashed"))
    }

    @Test
    fun `a file that is gone reads as null`() = runTest {
        server.enqueue(json(404, """{"error":{"code":404}}"""))
        assertNull(api.getFile("gone"))
    }

    @Test
    fun `an upload continues after the bytes Drive already has`() = runTest {
        val file = File(dir, "book.mp3").apply { writeBytes(ByteArray(10) { it.toByte() }) }
        val session = server.url("/upload/session").toString()
        // Drive already has bytes 0-4.
        server.enqueue(MockResponse().setResponseCode(308).setHeader("Range", "bytes=0-4"))
        server.enqueue(json(body = """{"id":"new","name":"book.mp3","md5Checksum":"m","size":"10"}"""))
        val progress = mutableListOf<Long>()
        val done = api.upload(session, file, "audio/mpeg") { progress += it }
        assertEquals("new", done?.id)
        val status = server.takeRequest()
        assertEquals("bytes */10", status.getHeader("Content-Range"))
        val chunk = server.takeRequest()
        assertEquals("bytes 5-9/10", chunk.getHeader("Content-Range"))
        assertEquals(5L, chunk.bodySize)
    }

    @Test
    fun `an expired upload session asks for a new one`() = runTest {
        val file = File(dir, "book.mp3").apply { writeBytes(ByteArray(10)) }
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(api.upload(server.url("/upload/old").toString(), file, "audio/mpeg") {})
    }

    @Test
    fun `an upload that stops moving forward fails instead of looping`() = runTest {
        val file = File(dir, "book.mp3").apply { writeBytes(ByteArray(10)) }
        server.enqueue(MockResponse().setResponseCode(308).setHeader("Range", "bytes=0-4"))
        repeat(5) { server.enqueue(MockResponse().setResponseCode(308).setHeader("Range", "bytes=0-4")) }
        val failed = runCatching { api.upload(server.url("/upload/stuck").toString(), file, "audio/mpeg") {} }
        assertTrue(failed.exceptionOrNull() is java.io.IOException)
    }

    @Test
    fun `a stale token is dropped and the call is tried once more`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(json(body = """{"id":"f1","name":"a","size":"1","md5Checksum":"x"}"""))
        assertNotNull(api.getFile("f1"))
        assertEquals(listOf("token-1"), invalidated)
        server.takeRequest()
        assertEquals("Bearer token-2", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `access that stays refused asks the user to reconnect`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        val failed = runCatching { api.getFile("f1") }
        assertTrue(failed.exceptionOrNull() is DriveAuthException)
    }

    @Test
    fun `a partial download continues where it stopped`() = runTest {
        val target = File(dir, "part.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        server.enqueue(
            MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 3-4/5")
                .setBody(okio.Buffer().write(byteArrayOf(4, 5)))
        )
        api.download("f1", target) {}
        assertEquals("bytes=3-", server.takeRequest().getHeader("Range"))
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5), target.readBytes().toList())
    }

    @Test
    fun `a part from the wrong place is never spliced in`() = runTest {
        val target = File(dir, "part.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        server.enqueue(
            MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-4/5")
                .setBody(okio.Buffer().write(byteArrayOf(1, 2, 3, 4, 5)))
        )
        try {
            api.download("f1", target) {}
            org.junit.Assert.fail("A wrong part must not be appended")
        } catch (_: java.io.IOException) {
        }
        assertTrue(!target.exists())
    }

    @Test
    fun `a download the server sends whole replaces the partial file`() = runTest {
        val target = File(dir, "part.mp3").apply { writeBytes(byteArrayOf(9, 9)) }
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(byteArrayOf(1, 2, 3))))
        api.download("f1", target) {}
        assertEquals(listOf<Byte>(1, 2, 3), target.readBytes().toList())
    }

    @Test
    fun `a renamed folder keeps its id and gets the new name`() = runTest {
        server.enqueue(json(body = """{"id":"f1","name":"Dune"}"""))
        api.rename("f1", "Dune")
        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertTrue(request.path!!.startsWith("/drive/v3/files/f1"))
        assertEquals("""{"name":"Dune"}""", request.body.readUtf8())
    }
}
